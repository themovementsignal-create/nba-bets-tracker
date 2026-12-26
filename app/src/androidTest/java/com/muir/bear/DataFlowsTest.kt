package com.muir.bear

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.muir.bear.data.BodyWeight
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseAlt
import com.muir.bear.data.ExerciseTidy
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.MuscleData
import com.muir.bear.data.Prefs
import com.muir.bear.data.SetKind
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.data.Template
import com.muir.bear.data.TemplateExercise
import com.muir.bear.data.TemplateKind
import com.muir.bear.data.Workout
import com.muir.bear.data.get
import com.muir.bear.data.put
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.seedFuel
import com.muir.bear.data.raiseOldDefaults
import com.muir.bear.data.seedIfNeeded
import com.muir.bear.domain.BlockReport
import com.muir.bear.domain.WeekPlan
import com.muir.bear.io.DataIO
import com.muir.bear.ui.Actions
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * The flows where data is at stake, on the real database: backup and restore, Strong import,
 * and a workout from template to finish. Each test leaves the database as it found it (it's
 * restored from a backup taken first), so the UI tour that runs afterwards sees the same app.
 */
@RunWith(AndroidJUnit4::class)
class DataFlowsTest {
    private val dao get() = Graph.dao
    private lateinit var original: String

    @Before fun snapshot() = runBlocking {
        seedIfNeeded(Graph.db)
        seedFuel(Graph.db)
        original = DataIO.backupJson()
    }

    @After fun putBack() = runBlocking {
        DataIO.restoreJson(original)
        Unit
    }

    private fun rowCounts(backup: String): Map<String, Int> {
        val tables = JSONObject(backup).getJSONObject("tables")
        return tables.keys().asSequence().associateWith { tables.getJSONArray(it).length() }
    }

    @Test fun backupThenRestoreBringsEverythingBack() = runBlocking {
        val day = LocalDate.of(2026, 1, 5).toEpochDay()
        val wid = dao.insertWorkout(Workout(name = "Round trip", startedAt = 1_000_000L, endedAt = 4_600_000L, rpe = 7, notes = "comma, \"quote\"\nnew line"))
        val exerciseId = dao.allExercises().first().id
        dao.insertSet(WorkoutSet(workoutId = wid, exerciseId = exerciseId, exerciseOrder = 0, setIndex = 0, weightKg = 102.5, reps = 5, completed = true, rpe = 8.5, kind = SetKind.DROP))
        dao.upsertBodyweight(BodyWeight(day = day, kg = 97.3))
        dao.putSetting(Setting("round_trip_test", "ä ✓"))
        val backup = DataIO.backupJson()
        val before = rowCounts(backup)

        // Change things, then restore.
        Actions.deleteWorkout(wid)
        dao.upsertBodyweight(BodyWeight(day = day + 1, kg = 120.0))
        dao.putSetting(Setting("round_trip_test", "changed"))
        val result = DataIO.restoreJson(backup)

        assertEquals(before.values.sum(), result.rows)
        assertEquals(before, rowCounts(DataIO.backupJson()))
        val w = dao.workout(wid)
        assertNotNull(w)
        assertEquals("comma, \"quote\"\nnew line", w!!.notes)
        val s = dao.sets(wid).single()
        assertEquals(102.5, s.weightKg!!, 1e-9)
        assertEquals(8.5, s.rpe!!, 1e-9)
        assertEquals(SetKind.DROP, s.kind)
        assertEquals(listOf(97.3), dao.allBodyweights().filter { it.day >= day }.map { it.kg })
        assertEquals("ä ✓", dao.setting("round_trip_test"))
    }

    @Test fun dailyBackupsAreSmallRestorableAndFew() = runBlocking {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val dir = java.io.File(context.filesDir, "backups").apply { deleteRecursively(); mkdirs() }
        // What an earlier version left behind: ten plain copies.
        val day = 86_400_000L
        (1..10).forEach { java.io.File(dir, "auto-old-$it.json").apply { writeText(original); setLastModified(System.currentTimeMillis() - it * day) } }

        DataIO.autoBackupIfDue(context)
        val files = DataIO.autoBackups(context)
        assertEquals(3, files.size)
        val new = files.first()
        assertTrue(new.name, new.name.endsWith(".json.gz"))
        assertTrue("not smaller: ${new.length()}", new.length() * 3 < original.length)
        // Not again the same day.
        DataIO.autoBackupIfDue(context)
        assertEquals(new.lastModified(), DataIO.autoBackups(context).first().lastModified())

        // The compressed one and an old plain one both restore.
        dao.putSetting(Setting("backup_test", "later"))
        DataIO.backupBeforeRestore(context)
        assertEquals(4, DataIO.autoBackups(context).size)
        DataIO.restoreJson(DataIO.readBackup(new))
        assertNull(dao.setting("backup_test"))
        assertEquals(rowCounts(original), rowCounts(DataIO.backupJson()))
        DataIO.restoreJson(DataIO.readBackup(files.last()))
        assertEquals(rowCounts(original), rowCounts(DataIO.backupJson()))
        // Undo: back to how it was before the restore.
        DataIO.restoreJson(DataIO.readBackup(DataIO.autoBackups(context).first { it.name.startsWith("before-restore-") }))
        assertEquals("later", dao.setting("backup_test"))
        dir.deleteRecursively()
        Unit
    }

    @Test fun oldNightsAreThinnedAndKeepTheirTotals() = runBlocking {
        val bed = 1_700_000_000_000L
        val ids = (0..1).map { n ->
            val from = bed + n * 86_400_000L
            val id = dao.insertSleep(com.muir.bear.data.Sleep(bedAt = from, wakeAt = from + 480 * 60_000L, tracked = true))
            dao.insertSleepSamples(List(480) { com.muir.bear.data.SleepSample(sleepId = id, at = from + it * 60_000L, movement = if (it < 15) 100f * (1 + it % 4) else 0f, noiseDb = 30f, snoreSec = if (it in 100..119) 30 else 0) })
            id
        }
        // Worked out from the full detail first...
        dao.putSetting(Setting(com.muir.bear.data.Settings.SLEEP_MEASURE, "old"))
        com.muir.bear.sleep.SleepTracker.remeasureNights()
        assertEquals(listOf(15, 15), ids.map { dao.sleep(it)!!.awakeMin })
        // ...then only the older night is merged. (Newest first: keep everything after it.)
        val newer = dao.allSleeps().count { it.tracked && it.wakeAt != null && it.bedAt > bed }
        com.muir.bear.sleep.SleepTracker.thinOldNights(keep = newer)
        val (old, recent) = ids.map { dao.sleepSamples(it) }
        assertTrue("${old.size} rows", old.size in 96..97)
        assertEquals(480, recent.size)
        assertEquals(recent.sumOf { it.snoreSec }, old.sumOf { it.snoreSec })
        assertEquals(15, dao.sleep(ids[0])!!.awakeMin)
    }

    @Test fun wrongGuessesAboutExercisesArePutRightOnce() = runBlocking {
        val raise = dao.insertExercise(Exercise(name = "Test Hanging Knee Raise", type = ExerciseType.WEIGHT_REPS, isCustom = true))
        val mine = dao.insertExercise(Exercise(name = "Test Cable Row", type = ExerciseType.WEIGHT_REPS, isCustom = true, muscles = "traps"))
        val wid = dao.insertWorkout(Workout(name = "Unweighted", startedAt = 1_000_000L, endedAt = 4_600_000L))
        dao.insertSets(List(5) { WorkoutSet(workoutId = wid, exerciseId = raise, exerciseOrder = 0, setIndex = it, reps = 10, completed = true) })
        dao.deleteSetting("exercises_corrected_v1")
        MuscleData.correctOnce()
        fun find(id: Long) = runBlocking { dao.allExercises().first { it.id == id } }
        assertEquals(ExerciseType.BODYWEIGHT, find(raise).type)
        assertEquals("abdominals", find(raise).muscles)
        assertEquals("your own choice stays", "traps", find(mine).muscles)
        // Changed back by hand: it stays that way.
        dao.updateExercise(find(raise).copy(type = ExerciseType.WEIGHT_REPS))
        MuscleData.correctOnce()
        assertEquals(ExerciseType.WEIGHT_REPS, find(raise).type)
    }

    @Test fun oneExerciseUnderTwoNamesIsJoinedWithEverySetKept() = runBlocking {
        val row = dao.insertExercise(Exercise(name = "Test DB Row", type = ExerciseType.WEIGHT_REPS, isCustom = true, muscles = "lats"))
        val rows = dao.insertExercise(Exercise(name = "Test Dumbbell Rows", type = ExerciseType.WEIGHT_REPS, isCustom = true, restSeconds = 75, notes = "elbow in"))
        val crawl = dao.insertExercise(Exercise(name = "Test Bear Crawl", type = ExerciseType.WEIGHT_REPS, isCustom = true))
        val other = dao.insertExercise(Exercise(name = "Test Barbell Row", type = ExerciseType.WEIGHT_REPS, isCustom = true))
        dao.insertAlt(ExerciseAlt(exerciseId = other, altExerciseId = rows))
        dao.insertAlt(ExerciseAlt(exerciseId = row, altExerciseId = rows)) // would point at itself
        dao.putSetting(Setting(Settings.MAIN_LIFTS, "$rows,$other"))
        val tid = dao.insertTemplate(Template(name = "Tidy test"))
        dao.insertTemplateExercise(TemplateExercise(templateId = tid, exerciseId = row, position = 0, target = "8-10"))
        val wid = dao.insertWorkout(Workout(name = "Rows", startedAt = 1_000_000L, endedAt = 4_600_000L))
        dao.insertSets(List(3) { WorkoutSet(workoutId = wid, exerciseId = row, exerciseOrder = 0, setIndex = it, weightKg = 30.0, reps = 8, completed = true) })
        dao.insertSets(List(4) { WorkoutSet(workoutId = wid, exerciseId = rows, exerciseOrder = 1, setIndex = it, weightKg = 32.0, reps = 8, completed = true) })
        dao.insertSet(WorkoutSet(workoutId = wid, exerciseId = crawl, exerciseOrder = 2, setIndex = 0, reps = 20, completed = true, target = "20m"))
        val before = dao.allSets().size

        // No safety backup, no changes; and it's tried again next time.
        dao.deleteSetting("exercises_corrected_v2")
        ExerciseTidy.tidyOnce { error("disk full") }
        assertNotNull(dao.exercise(rows))
        assertEquals(ExerciseType.WEIGHT_REPS, dao.exercise(crawl)!!.type)

        var saved = 0
        ExerciseTidy.tidyOnce { saved++ }
        assertEquals(1, saved)
        assertEquals("no set lost", before, dao.allSets().size)
        assertNull(dao.exercise(rows))
        assertEquals(7, dao.countSets(row))
        val kept = dao.exercise(row)!!
        assertEquals("gaps filled, the rest its own", listOf("elbow in", "lats", "120"), listOf(kept.notes, kept.muscles, "${kept.restSeconds}"))
        assertEquals(listOf(row), dao.alternatives(other).map { it.id })
        assertTrue(dao.alternatives(row).isEmpty())
        assertEquals("$row,$other", dao.setting(Settings.MAIN_LIFTS))
        assertNotNull("a barbell row is another exercise", dao.exercise(other))
        assertEquals(ExerciseType.LOAD_DISTANCE, dao.exercise(crawl)!!.type)
        assertEquals(20.0, dao.sets(wid).single { it.exerciseId == crawl }.distanceM!!, 1e-9)
        ExerciseTidy.tidyOnce { saved++ }
        assertEquals("once only", 1, saved)
        // And a plan that says "Dumbbell Row" finds it, instead of making another.
        assertEquals(row, Actions.quickExercise("test dumbbell row", ExerciseType.WEIGHT_REPS, 90).id)
    }

    @Test fun oldStartingValuesGoUpOnceAndYourOwnStay() = runBlocking {
        suspend fun rest(name: String, seconds: Int) = dao.exerciseByName(name)!!.let { dao.updateExercise(it.copy(restSeconds = seconds)) }
        rest("Seated Calf Raise", 60)
        rest("Face Pull", 45) // changed by you
        rest("Bench Press", 60) // never a 60 s lift of Bear's, so your choice
        val own = dao.insertExercise(Exercise(name = "Test Cable Curl", type = ExerciseType.WEIGHT_REPS, isCustom = true, restSeconds = 60))
        dao.put(Prefs.MONTHLY_SESSION_TARGET, 8)
        dao.deleteSetting("data_defaults_2026_12")
        raiseOldDefaults(Graph.db)
        assertEquals(listOf(90, 45, 60), listOf("Seated Calf Raise", "Face Pull", "Bench Press").map { dao.exerciseByName(it)!!.restSeconds })
        assertEquals(60, dao.exercise(own)!!.restSeconds)
        assertEquals(9, dao.get(Prefs.MONTHLY_SESSION_TARGET))
        // Once only: what you choose afterwards stays.
        dao.put(Prefs.MONTHLY_SESSION_TARGET, 8)
        raiseOldDefaults(Graph.db)
        assertEquals(8, dao.get(Prefs.MONTHLY_SESSION_TARGET))
        // A much lower or higher target was a choice, not the old default.
        dao.put(Prefs.MONTHLY_SESSION_TARGET, 4)
        dao.deleteSetting("data_defaults_2026_12")
        raiseOldDefaults(Graph.db)
        assertEquals(4, dao.get(Prefs.MONTHLY_SESSION_TARGET))
        // As the app starts: the other tests see Bear's own values.
        rest("Face Pull", 90)
        rest("Bench Press", 150)
        dao.put(Prefs.MONTHLY_SESSION_TARGET, Prefs.MONTHLY_SESSION_TARGET.default)
    }

    @Test fun restoreRefusesAFileThatIsNotABackup() = runBlocking {
        val failed = runCatching { DataIO.restoreJson("""{"app":"something else","tables":{}}""") }.isFailure
        assertTrue(failed)
        assertEquals(rowCounts(original), rowCounts(DataIO.backupJson()))
    }

    @Test fun strongImportAddsWorkoutsOnceAndKeepsWarmups() = runBlocking {
        val csv = listOf(
            "Date,Workout Name,Duration,Exercise Name,Set Order,Weight,Reps,Distance,Seconds,Notes,Workout Notes,RPE",
            "2024-03-04 07:30:00,Import test A,1h 5m,Zercher Squat Import Test,W,60,5,0,0,,,",
            "2024-03-04 07:30:00,Import test A,1h 5m,Zercher Squat Import Test,1,100,5,0,0,,,8",
            "2024-03-04 07:30:00,Import test A,1h 5m,Dead Hang,1,0,0,0,45,,,",
            "2024-03-06 18:00:00,Import test B,45m,Assisted Dip Import Test,1,20,8,0,0,,,",
            "2024-03-06 18:00:00,Import test B,45m,Assisted Dip Import Test,Rest Timer,0,0,0,90,,,",
        ).joinToString("\n")

        val first = DataIO.importStrong(csv)
        assertEquals(2, first.workouts)
        assertEquals(4, first.sets)
        assertEquals(0, first.duplicates)
        assertTrue(first.newExercises.toString(), "Zercher Squat Import Test" in first.newExercises)

        val again = DataIO.importStrong(csv)
        assertEquals(0, again.workouts)
        assertEquals(2, again.duplicates)

        val a = dao.allWorkouts().single { it.name == "Import test A" }
        assertEquals(65L * 60_000, a.endedAt!! - a.startedAt)
        val sets = dao.sets(a.id)
        assertEquals(listOf(SetKind.WARMUP, SetKind.NORMAL), sets.filter { it.exerciseOrder == 0 }.map { it.kind })
        assertEquals(45, sets.single { it.exerciseOrder == 1 }.seconds)
        // "Assisted" weights are stored as negative (help, not load).
        val b = dao.allWorkouts().single { it.name == "Import test B" }
        assertEquals(-20.0, dao.sets(b.id).single().weightKg!!, 1e-9)
    }

    @Test fun quickExerciseCreatesOnceAndBringsBackArchived() = runBlocking {
        val made = Actions.quickExercise("  Assault   Bike ", ExerciseType.TIMED, 45)
        assertEquals("Assault Bike", made.name)
        assertEquals(ExerciseType.TIMED, made.type)
        assertEquals(45, made.restSeconds)
        assertTrue(made.isCustom)
        // Same name again (any case): the same exercise, not a duplicate or a crash.
        assertEquals(made.id, Actions.quickExercise("assault bike", ExerciseType.WEIGHT_REPS, 120).id)
        // An archived one comes back instead of failing on the unique name.
        dao.updateExercise(made.copy(archived = true))
        val back = Actions.quickExercise("Assault Bike", ExerciseType.TIMED, 45)
        assertEquals(made.id, back.id)
        assertTrue(!back.archived && dao.exercise(made.id)?.archived == false)
    }

    @Test fun workoutFromTemplateToFinish() = runBlocking {
        val items = dao.allTemplateExercises().groupBy { it.templateId }
        val template = dao.allTemplates().first { it.kind == TemplateKind.STRENGTH && items[it.id].orEmpty().isNotEmpty() }
        val planned = items.getValue(template.id).sumOf { it.sets }

        val wid = Actions.startWorkout(template.id)
        val workout = dao.workout(wid)!!
        assertEquals(template.name, workout.name)
        assertNull(workout.endedAt)
        val sets = dao.sets(wid)
        assertEquals(planned, sets.size)

        // Tick two sets; the rest are left undone and removed at the finish.
        sets.take(2).forEach { dao.updateSet(it.copy(completed = true, completedAt = System.currentTimeMillis(), reps = it.reps ?: 5)) }
        Actions.finishWorkout(wid, rpe = 8, notes = "test")

        val done = dao.workout(wid)!!
        assertNotNull(done.endedAt)
        assertEquals(8, done.rpe)
        assertEquals(2, dao.sets(wid).size)
        assertTrue(dao.sets(wid).all { it.completed })
    }

    /** Going round together, apart again, and in another order: every set stays, with what was logged. */
    @Test fun supersetAndOrderKeepEverySet() = runBlocking {
        val ids = listOf("Round A", "Round B", "Round C").map { dao.insertExercise(Exercise(name = it, type = ExerciseType.WEIGHT_REPS)) }
        val wid = dao.insertWorkout(Workout(name = "Rounds", startedAt = System.currentTimeMillis()))
        ids.forEachIndexed { o, e -> dao.insertSets((0..2).map { WorkoutSet(workoutId = wid, exerciseId = e, exerciseOrder = o, setIndex = it, weightKg = 10.0 * o + it, reps = 5, completed = o == 0 && it == 0) }) }
        suspend fun groups() = dao.sets(wid).groupBy { it.exerciseOrder }.toSortedMap().values.map { g -> g.minOf { it.id } }
        suspend fun logged() = dao.sets(wid).map { listOf(it.id, it.exerciseId, it.setIndex, it.weightKg, it.reps, it.completed) }.toSet()
        val (a, b, c) = groups()
        val before = logged()

        Actions.setSuperset(wid, listOf(a, c), "A", listOf(a, c, b))
        assertEquals(listOf(a, c, b), groups())
        assertEquals(setOf(ids[0], ids[2]), dao.sets(wid).filter { it.superset == "A" }.map { it.exerciseId }.toSet())
        assertEquals(before, logged())

        Actions.addRound(wid, listOf(0, 1))
        assertEquals(listOf(4, 4, 3), dao.sets(wid).groupBy { it.exerciseOrder }.toSortedMap().values.map { it.size })
        assertTrue("a new round joins the superset", dao.sets(wid).filter { it.exerciseOrder < 2 }.all { it.superset == "A" })

        Actions.setSuperset(wid, listOf(a, c), "")
        assertTrue(dao.sets(wid).all { it.superset.isEmpty() })
        Actions.reorderExercises(wid, listOf(b, a, c))
        assertEquals(listOf(b, a, c), groups())
        assertTrue(logged().containsAll(before))
    }

    @Test fun setsPutAsideGoIntoTheNextWorkoutOnce() = runBlocking {
        val t = dao.allTemplates().first { it.kind == TemplateKind.STRENGTH && dao.templateExercisesList(it.id).any { te -> !te.warmup } }
        val items = dao.templateExercisesList(t.id)
        val inIt = items.first { !it.warmup }
        val other = dao.allExercises().first { e -> items.none { it.exerciseId == e.id } }
        dao.putSetting(Setting(Settings.ACTIVE_VENUE, ""))
        Actions.addToNext(inIt.exerciseId, 2)
        Actions.addToNext(other.id, 1)
        Actions.addToNext(other.id, 2)
        val wid = Actions.startWorkout(t.id)
        val sets = dao.sets(wid)
        val before = items.filter { it.exerciseId == inIt.exerciseId }.sumOf { it.sets }
        assertEquals("on top of its own sets", before + 2, sets.count { it.exerciseId == inIt.exerciseId })
        assertEquals("a new one, at the end", List(3) { sets.maxOf { it.exerciseOrder } }, sets.filter { it.exerciseId == other.id }.map { it.exerciseOrder })
        assertTrue("used up", dao.get(Prefs.NEXT_EXTRAS).isEmpty())
        // In a workout, it goes straight in.
        Actions.addToNext(other.id, 1)
        assertEquals(4, dao.sets(wid).count { it.exerciseId == other.id })
        assertTrue(dao.get(Prefs.NEXT_EXTRAS).isEmpty())
        Actions.discardWorkout(wid)
    }

    @Test fun mainLiftsFollowAJoinAndAnImport() = runBlocking {
        val keep = dao.insertExercise(Exercise(name = "Join Keep Lift", type = ExerciseType.WEIGHT_REPS))
        val gone = dao.insertExercise(Exercise(name = "Join Gone Lift", type = ExerciseType.WEIGHT_REPS))
        dao.put(Prefs.MAIN_LIFTS, listOf(gone, keep))
        dao.put(Prefs.NEXT_EXTRAS, listOf(WeekPlan.Sets(gone, 2)))
        ExerciseTidy.join(keep, gone)
        assertEquals(listOf(keep), dao.get(Prefs.MAIN_LIFTS))
        assertEquals(listOf(WeekPlan.Sets(keep, 2)), dao.get(Prefs.NEXT_EXTRAS))

        // An ordinary file leaves your choices alone; a program that names its own replaces them.
        DataIO.importTemplates(DataIO.TEMPLATE_EXAMPLE_CSV)
        assertEquals(listOf(keep), dao.get(Prefs.MAIN_LIFTS))
        val preview = DataIO.previewTemplates(BlockReport.IMPORT_EXAMPLE)
        assertEquals(listOf("Back Squat"), preview.templates.single().items.filter { it.main }.map { it.name })
        assertEquals("a preview changes nothing", listOf(keep), dao.get(Prefs.MAIN_LIFTS))
        DataIO.importTemplates(BlockReport.IMPORT_EXAMPLE)
        assertEquals(listOf("Back Squat"), dao.get(Prefs.MAIN_LIFTS).map { dao.exercise(it)!!.name })
        assertEquals(listOf("lats", "hamstrings"), dao.get(Prefs.PUSH_MUSCLES))
    }
}
