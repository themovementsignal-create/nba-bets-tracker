package com.muir.bear.io

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.room.withTransaction
import com.muir.bear.BuildConfig
import com.muir.bear.ErrorLog
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.MuscleData
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.Prefs
import com.muir.bear.data.put
import com.muir.bear.data.Workout
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Backups
import com.muir.bear.domain.ExerciseNames
import com.muir.bear.domain.Calc
import com.muir.bear.domain.MainLifts
import com.muir.bear.domain.StrongCsv
import com.muir.bear.domain.TemplateImport
import com.muir.bear.data.Template
import com.muir.bear.data.TemplateExercise
import com.muir.bear.data.TemplateKind
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Backup, restore, export and import.
 *
 * The JSON backup is a generic dump of every table (column name → value), so it keeps working as the
 * schema grows: restore only copies columns that exist in the current database.
 */
object DataIO {

    private val skipTables = setOf("android_metadata", "room_master_table", "sqlite_sequence")

    private fun tables(): List<String> {
        val db = Graph.db.openHelper.readableDatabase
        val names = mutableListOf<String>()
        db.query("SELECT name FROM sqlite_master WHERE type = 'table'").use { c ->
            while (c.moveToNext()) names += c.getString(0)
        }
        return names.filter { it !in skipTables && !it.startsWith("sqlite_") }.sorted()
    }

    /** Full backup of every table as JSON. Must be called off the main thread. */
    fun backupJson(): String {
        val root = JSONObject()
        // Keep this marker as "training" so backups from earlier builds (Sig) still restore.
        root.put("app", "training")
        root.put("format", 1)
        root.put("schemaVersion", Graph.db.openHelper.readableDatabase.version)
        root.put("build", BuildConfig.VERSION_CODE)
        root.put("createdAt", System.currentTimeMillis())
        val data = JSONObject()
        val db = Graph.db.openHelper.readableDatabase
        for (table in tables()) {
            val rows = JSONArray()
            db.query("SELECT * FROM `$table`").use { c ->
                while (c.moveToNext()) {
                    val row = JSONObject()
                    for (i in 0 until c.columnCount) {
                        val v: Any? = when (c.getType(i)) {
                            Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                            Cursor.FIELD_TYPE_INTEGER -> c.getLong(i)
                            Cursor.FIELD_TYPE_FLOAT -> c.getDouble(i)
                            Cursor.FIELD_TYPE_BLOB -> JSONObject.NULL
                            else -> c.getString(i)
                        }
                        row.put(c.getColumnName(i), v)
                    }
                    rows.put(row)
                }
            }
            data.put(table, rows)
        }
        root.put("tables", data)
        return root.toString()
    }

    data class RestoreResult(val tables: Int, val rows: Int)

    /** Replaces ALL data with the backup. Must be called off the main thread. */
    suspend fun restoreJson(text: String): RestoreResult {
        val root = JSONObject(text)
        require(root.optString("app") == "training") { "This doesn't look like a Bear backup file." }
        val data = root.getJSONObject("tables")
        val existing = tables()
        var rowCount = 0
        var tableCount = 0
        Graph.db.withTransaction {
            val db = Graph.db.openHelper.writableDatabase
            for (table in existing) db.execSQL("DELETE FROM `$table`")
            for (table in existing) {
                val rows = data.optJSONArray(table) ?: continue
                val columns = mutableSetOf<String>()
                db.query("PRAGMA table_info(`$table`)").use { c ->
                    val nameIdx = c.getColumnIndex("name")
                    while (c.moveToNext()) columns += c.getString(nameIdx)
                }
                tableCount++
                for (i in 0 until rows.length()) {
                    val row = rows.getJSONObject(i)
                    val cols = row.keys().asSequence().filter { it in columns }.toList()
                    if (cols.isEmpty()) continue
                    val args = cols.map { k -> if (row.isNull(k)) null else row.get(k) }.toTypedArray()
                    val sql = "INSERT OR REPLACE INTO `$table` (${cols.joinToString { "`$it`" }}) VALUES (${cols.joinToString { "?" }})"
                    db.execSQL(sql, args)
                    rowCount++
                }
            }
        }
        // Backups from before v3 have no muscles; fill them in again.
        MuscleData.fillMissing()
        // Backups from before v8 have no Fuel data; put the default rules and snacks back.
        com.muir.bear.data.seedFuel(Graph.db)
        return RestoreResult(tableCount, rowCount)
    }

    private val csvTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)

    private fun csv(v: Any?): String {
        val s = v?.toString() ?: ""
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** Workouts in a Strong-compatible CSV (kg, metres). */
    suspend fun workoutsCsv(): String {
        val dao = Graph.dao
        val exercises = dao.allExercises().associateBy { it.id }
        val workouts = dao.allWorkouts().filter { it.endedAt != null }.associateBy { it.id }
        val sets = dao.allSets().filter { it.completed && it.workoutId in workouts }
            .sortedWith(compareBy({ workouts.getValue(it.workoutId).startedAt }, { it.exerciseOrder }, { it.setIndex }))
        val sb = StringBuilder()
        sb.append("Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Weight Unit,Reps,Distance,Distance Unit,Seconds,Notes,Workout Notes,RPE\n")
        val zone = ZoneId.systemDefault()
        for (s in sets) {
            val w = workouts.getValue(s.workoutId)
            val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(w.startedAt), zone).format(csvTime)
            val durMin = w.endedAt?.let { ((it - w.startedAt) / 60_000).toInt() } ?: 0
            val order = if (s.kind.isNotEmpty()) s.kind else (s.setIndex + 1).toString()
            sb.append(
                listOf(
                    date, w.name, "${durMin}m", exercises[s.exerciseId]?.name ?: "Unknown", order,
                    Calc.fmt(s.weightKg), "kg", s.reps ?: "", Calc.fmt(s.distanceM), "m", s.seconds ?: "",
                    // Strong's RPE column is per set (session RPE lives in the JSON backup).
                    "", w.notes, s.rpe?.let { Calc.fmt(it) } ?: "",
                ).joinToString(",") { csv(it) }
            ).append('\n')
        }
        return sb.toString()
    }

    /** Writes JSON + CSV to the cache and opens the share sheet. */
    suspend fun shareExport(context: Context): Intent {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val stamp = LocalDate.now().toString()
        val json = File(dir, "bear-backup-$stamp.json").apply { writeText(backupJson()) }
        val csvFile = File(dir, "training-workouts-$stamp.csv").apply { writeText(workoutsCsv()) }
        val authority = "${context.packageName}.files"
        val uris = arrayListOf(
            FileProvider.getUriForFile(context, authority, json),
            FileProvider.getUriForFile(context, authority, csvFile),
        )
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "Bear backup $stamp")
            clipData = ClipData.newRawUri("backup", uris[0]).apply { addItem(ClipData.Item(uris[1])) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, "Save or send backup")
    }

    fun writeToUri(context: Context, uri: Uri, text: String) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
            ?: error("Could not open the chosen file")
    }

    /** A backup or CSV the user picked; compressed backups are unpacked. */
    fun readUri(context: Context, uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use { Backups.text(it.readBytes()) }
            ?: error("Could not open the chosen file")

    private fun backupDir(context: Context) = File(context.filesDir, "backups").apply { mkdirs() }

    /** Writes a compressed backup, checks it reads back exactly, and only then lets older ones go. */
    private fun writeBackup(context: Context, name: String) {
        val dir = backupDir(context)
        val json = backupJson()
        val part = File(dir, "$name.part")
        part.writeBytes(Backups.compress(json))
        check(Backups.text(part.readBytes()) == json) { "The backup didn't read back correctly" }
        check(part.renameTo(File(dir, "$name.json.gz"))) { "The backup couldn't be saved" }
        val files = dir.listFiles().orEmpty()
        val old = Backups.toDelete(files.map { it.name to it.lastModified() }).toSet()
        files.filter { it.name in old }.forEach { it.delete() }
    }

    /**
     * Daily automatic backup into app storage, which Android's own backup also copies as long as
     * everything stays under 25 MB: so they're compressed, and only the last few are kept.
     */
    fun autoBackupIfDue(context: Context) {
        try {
            val latest = backupDir(context).listFiles().orEmpty()
                .filter { it.name.startsWith(Backups.DAILY) && it.name.endsWith(".gz") }.maxOfOrNull { it.lastModified() }
            if (latest != null && System.currentTimeMillis() - latest < 20 * 3600_000L) return
            writeBackup(context, "${Backups.DAILY}${LocalDate.now()}")
        } catch (e: Exception) {
            ErrorLog.log("BACKUP", "Automatic backup failed", e)
        }
    }

    /** The copy taken just before a restore replaces everything. Throws if it can't be made. */
    fun backupBeforeRestore(context: Context) = writeBackup(context, "${Backups.BEFORE_RESTORE}${System.currentTimeMillis()}")

    /** The copy taken just before exercises are joined or corrected. Throws if it can't be made. */
    fun backupBeforeTidy(context: Context) = writeBackup(context, "${Backups.BEFORE_TIDY}${System.currentTimeMillis()}")

    /** Backups on this phone, newest first. */
    fun autoBackups(context: Context): List<File> =
        backupDir(context).listFiles().orEmpty().filter { !it.name.endsWith(".part") }.sortedByDescending { it.lastModified() }

    fun readBackup(file: File): String = Backups.text(file.readBytes())

    // ---------------- Strong import ----------------

    data class ImportResult(
        val workouts: Int,
        val sets: Int,
        val duplicates: Int,
        val newExercises: List<String>,
        val skippedRows: Int,
        val problems: List<String>,
    )

    /** Candidate names for matching Strong's "Deadlift (Trap bar)" style to "Trap Bar Deadlift". */
    private fun candidates(name: String): List<String> {
        val m = Regex("^(.*)\\((.*)\\)\\s*$").find(name.trim())
        val list = mutableListOf(name)
        if (m != null) {
            val base = m.groupValues[1].trim()
            val qual = m.groupValues[2].trim()
            list += "$qual $base"
            list += base
        }
        return list
    }

    private fun inferType(name: String, rows: List<StrongCsv.Row>): String {
        val n = name.lowercase(Locale.ROOT)
        return when {
            rows.any { (it.distanceM ?: 0.0) > 0 } -> ExerciseType.LOAD_DISTANCE
            rows.any { (it.seconds ?: 0) > 0 } && rows.none { (it.reps ?: 0) > 0 } -> ExerciseType.TIMED
            listOf("assisted", "chin up", "chin-up", "pull up", "pull-up", "dip", "push up", "push-up", "muscle up")
                .any { n.contains(it) } -> ExerciseType.BODYWEIGHT
            else -> ExerciseType.WEIGHT_REPS
        }
    }

    suspend fun importStrong(text: String): ImportResult {
        val parsed = StrongCsv.parse(text)
        val dao = Graph.dao
        val zone = ZoneId.systemDefault()
        var workouts = 0
        var sets = 0
        var duplicates = 0
        val created = mutableListOf<String>()
        Graph.db.withTransaction {
            val library = ExerciseNames.Index(dao.allExercises())
            val allRowsByExercise = parsed.workouts.flatMap { it.rows }.groupBy { it.exercise }

            suspend fun exerciseFor(name: String): Exercise {
                for (c in candidates(name)) library.find(c)?.let { return it }
                val type = inferType(name, allRowsByExercise[name].orEmpty())
                val e = Exercise(name = name.trim(), type = type, isCustom = true)
                val id = dao.insertExercise(e)
                val saved = e.copy(id = id)
                library.add(saved)
                created += name.trim()
                return saved
            }

            for (w in parsed.workouts) {
                val start = w.start.atZone(zone).toInstant().toEpochMilli()
                if (dao.countWorkoutsAt(start, w.name) > 0) {
                    duplicates++
                    continue
                }
                val end = start + (w.durationMin ?: 60) * 60_000L
                val wid = dao.insertWorkout(
                    Workout(name = w.name, startedAt = start, endedAt = end, notes = w.notes, source = "strong")
                )
                workouts++
                val order = w.rows.map { it.exercise }.distinct()
                val toInsert = mutableListOf<WorkoutSet>()
                for ((exIndex, exName) in order.withIndex()) {
                    val ex = exerciseFor(exName)
                    val assisted = exName.lowercase(Locale.ROOT).contains("assisted")
                    w.rows.filter { it.exercise == exName }.forEachIndexed { i, r ->
                        val weight = r.weightKg?.let { if (assisted && it > 0) -it else it }
                        toInsert += WorkoutSet(
                            workoutId = wid, exerciseId = ex.id, exerciseOrder = exIndex, setIndex = i,
                            weightKg = weight?.takeIf { it != 0.0 || ex.type == ExerciseType.WEIGHT_REPS },
                            reps = r.reps, seconds = r.seconds, distanceM = r.distanceM,
                            completed = true, completedAt = start, kind = r.kind,
                            rpe = r.rpe?.takeIf { it in 1.0..10.0 },
                        )
                    }
                }
                dao.insertSets(toInsert)
                sets += toInsert.size
            }
        }
        MuscleData.fillMissing()
        return ImportResult(workouts, sets, duplicates, created, parsed.skippedRows, parsed.problems)
    }

    // ---------- Templates from a JSON or CSV file ----------

    /** One exercise as it will be imported: [matched] is the library exercise it maps to, or null if new. */
    data class PreviewItem(
        val name: String,
        val matched: String?,
        val type: String,
        val sets: Int,
        val target: String,
        /** The rest that will apply: your library's for a matched exercise, else the file's (or 2:00). */
        val restSeconds: Int,
        /** The file asked for a different rest on an exercise you already have (yours is kept). */
        val fileRestIgnored: Boolean,
        val superset: String = "",
        val warmup: Boolean = false,
        val main: Boolean = false,
    )

    /** One template as it will be imported; [name] already has "(2)" if the file's name is taken. */
    data class PreviewTemplate(val fileName: String, val name: String, val notes: String, val items: List<PreviewItem>)

    data class TemplatePreview(
        val templates: List<PreviewTemplate>,
        val newExercises: List<String>,
        val problems: List<String>,
        /** Muscles the file pushes. These, and the exercises marked [PreviewItem.main], would replace yours. */
        val push: List<String> = emptyList(),
    )

    data class TemplateImportResult(val templates: List<String>, val newExercises: List<String>, val problems: List<String>)

    private fun findExercise(name: String, library: ExerciseNames.Index): Exercise? = candidates(name).firstNotNullOfOrNull(library::find)

    /** The type a new exercise gets: from the file, else guessed from its target and name. */
    private fun newType(item: TemplateImport.Item): String {
        val target = item.target.trim().lowercase(Locale.ROOT)
        return item.type ?: when {
            Regex("^\\d+\\s*(s|sec|secs)$").matches(target) -> ExerciseType.TIMED
            Regex("^\\d+\\s*m$").matches(target) -> ExerciseType.LOAD_DISTANCE
            else -> inferType(item.exercise, emptyList())
        }
    }

    /** Unique template names, adding "(2)", "(3)"… where one is already taken. */
    private fun uniqueNames(wanted: List<String>, taken: Collection<String>): List<String> {
        val names = taken.map { it.lowercase(Locale.ROOT) }.toMutableSet()
        return wanted.map { w ->
            var name = w.trim()
            var n = 2
            while (name.lowercase(Locale.ROOT) in names) name = "${w.trim()} (${n++})"
            names += name.lowercase(Locale.ROOT)
            name
        }
    }

    /** Exactly what importing [text] would add, without changing anything. */
    suspend fun previewTemplates(text: String): TemplatePreview {
        val parsed = TemplateImport.parse(text)
        val dao = Graph.dao
        val library = ExerciseNames.Index(dao.allExercises())
        val names = uniqueNames(parsed.templates.map { it.name }, dao.allTemplates().map { it.name })
        val templates = parsed.templates.mapIndexed { i, plan ->
            PreviewTemplate(plan.name, names[i], plan.notes, plan.items.map { item ->
                val ex = findExercise(item.exercise, library)
                PreviewItem(
                    item.exercise.trim(), ex?.name, ex?.type ?: newType(item), item.sets, item.target,
                    restSeconds = ex?.restSeconds ?: item.restSeconds ?: 120,
                    fileRestIgnored = ex != null && item.restSeconds != null && item.restSeconds != ex.restSeconds,
                    superset = item.superset,
                    warmup = item.warmup,
                    main = item.main && !item.warmup,
                )
            })
        }
        val unknown = templates.flatMap { it.items }.filter { it.matched == null }.map { it.name }.distinctBy(ExerciseNames::key)
        return TemplatePreview(templates, unknown, parsed.problems, parsed.push)
    }

    /**
     * Adds the templates in [text]. Exercises are matched to the library by name; ones it doesn't
     * know are added as custom exercises (type from the file, or guessed). Never changes or removes
     * anything that's already there: a name already in use gets "(2)" added. Main lifts marked in the
     * file, and muscles it pushes, become yours (the review says so first).
     */
    suspend fun importTemplates(text: String, only: Set<Int>? = null): TemplateImportResult {
        val all = TemplateImport.parse(text)
        // [only]: indexes of the templates you kept ticked in the review.
        val parsed = all.copy(templates = all.templates.filterIndexed { i, _ -> only == null || i in only })
        val dao = Graph.dao
        val added = mutableListOf<String>()
        val created = mutableListOf<String>()
        Graph.db.withTransaction {
            val library = ExerciseNames.Index(dao.allExercises())
            val existing = dao.allTemplates()
            val unique = uniqueNames(parsed.templates.map { it.name }, existing.map { it.name })
            var order = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
            val main = mutableListOf<Long>()
            for ((pi, plan) in parsed.templates.withIndex()) {
                val name = unique[pi]
                val tid = dao.insertTemplate(Template(name = name, kind = TemplateKind.STRENGTH, sortOrder = order++, notes = plan.notes))
                plan.items.forEachIndexed { pos, item ->
                    val ex = findExercise(item.exercise, library) ?: run {
                        val e = Exercise(name = item.exercise.trim(), type = newType(item), isCustom = true, restSeconds = item.restSeconds ?: 120, notes = item.notes)
                        val saved = e.copy(id = dao.insertExercise(e))
                        library.add(saved)
                        created += saved.name
                        saved
                    }
                    if (item.main && !item.warmup) main += ex.id
                    dao.insertTemplateExercise(
                        TemplateExercise(
                            templateId = tid, exerciseId = ex.id, position = pos, sets = item.sets, target = item.target,
                            superset = item.superset, warmup = item.warmup,
                        ),
                    )
                }
                added += name
            }
            if (main.isNotEmpty()) dao.put(Prefs.MAIN_LIFTS, main.distinct().take(MainLifts.MOST))
            if (parsed.push.isNotEmpty()) dao.put(Prefs.PUSH_MUSCLES, parsed.push)
        }
        MuscleData.fillMissing()
        return TemplateImportResult(added, created, parsed.problems)
    }

    /** A small example file to start from (CSV opens in any spreadsheet app). */
    const val TEMPLATE_EXAMPLE_CSV = """template,exercise,sets,reps,rest,type,superset,warmup,notes
Session 3 · Full Body,Dead Hang,2,30s,60,timed,,yes,Heavy lower
,Back Squat,4,5,3:00,,,,
,Bench Press,4,6,2:30,,,,
,Chin-up,3,6-8,90,bodyweight,A,,
,Plank,3,45s,60,timed,A,,
Session 4 · Conditioning,Sled Push,4,20m,2:00,distance,,,
,Farmer Carry,3,30m,90,distance,,,
"""
}
