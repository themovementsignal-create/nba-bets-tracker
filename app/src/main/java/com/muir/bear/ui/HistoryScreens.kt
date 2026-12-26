@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.isWarmup
import com.muir.bear.domain.scoreText
import com.muir.bear.domain.setScore
import com.muir.bear.domain.setVolume
import com.muir.bear.domain.scoreLabel
import com.muir.bear.domain.describeSet
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Equipment
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseAlt
import com.muir.bear.data.ExerciseTidy
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.MuscleData
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.Strength
import com.muir.bear.domain.TrainingLoad
import com.muir.bear.domain.Stairs
import com.muir.bear.io.DataIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlinx.coroutines.withContext

// ---------- Personal records ----------


data class PrLine(val label: String, val value: String, val date: Long)

fun personalRecords(type: String, history: List<SetWithTime>, bodyKg: Double): List<PrLine> {
    val working = history.filter { !it.set.isWarmup }
    if (working.isEmpty()) return emptyList()
    val out = mutableListOf<PrLine>()
    fun best(label: String, selector: (WorkoutSet) -> Double?, show: (SetWithTime) -> String) {
        val b = working.filter { (selector(it.set) ?: 0.0) > 0 }.maxByOrNull { selector(it.set) ?: 0.0 } ?: return
        out += PrLine(label, show(b), b.startedAt)
    }
    when (type) {
        ExerciseType.TIMED -> {
            best("Longest hold", { it.seconds?.toDouble() }) { "${it.set.seconds}s" }
            best("Heaviest load", { it.weightKg }) { describeSet(type, it.set) }
        }
        ExerciseType.LOAD_DISTANCE -> {
            best("Heaviest load", { it.weightKg }) { describeSet(type, it.set) }
            best("Longest distance", { it.distanceM }) { describeSet(type, it.set) }
            best("Best load × distance", { (it.weightKg ?: 0.0) * (it.distanceM ?: 0.0) }) { describeSet(type, it.set) }
        }
        ExerciseType.FLOORS -> {
            best("Most floors", { it.reps?.toDouble() }) { describeSet(type, it.set) }
            best("Best pace", { Stairs.perMin(it.reps ?: 0, ((it.seconds ?: 0) / 60.0).roundToInt()) }) {
                "${Stairs.perMin(it.set.reps ?: 0, ((it.set.seconds ?: 0) / 60.0).roundToInt())} floors/min (${describeSet(type, it.set)})"
            }
        }
        else -> {
            if (type == ExerciseType.BODYWEIGHT) {
                best("Best set", { setScore(type, it, bodyKg) }) { describeSet(type, it.set) }
            } else {
                best("Estimated 1RM", { setScore(type, it, bodyKg) }) { "${Calc.fmt(halfKg(setScore(type, it.set, bodyKg)))} kg (${describeSet(type, it.set)})" }
                // Only from sets you rated: counts the reps left in the tank too.
                best("Effort-adjusted 1RM", { if (it.rpe != null) Strength.e1rm(it.weightKg ?: 0.0, it.reps ?: 0, it.rpe) else null }) {
                    "${Calc.fmt(halfKg(Strength.e1rm(it.set.weightKg ?: 0.0, it.set.reps ?: 0, it.set.rpe)))} kg " +
                        "(${describeSet(type, it.set)} @ ${Calc.fmt(it.set.rpe)})"
                }
            }
            best("Heaviest weight", { it.weightKg }) { describeSet(type, it.set) }
            // Reps done with help aren't your most reps.
            best("Most reps", { s -> s.reps?.toDouble()?.takeIf { (s.weightKg ?: 0.0) >= 0 } }) { describeSet(type, it.set) }
            best("Best set volume", { setVolume(type, it) }) {
                "${Calc.fmt((it.set.weightKg ?: 0.0) * (it.set.reps ?: 0))} kg (${describeSet(type, it.set)})"
            }
        }
    }
    return out
}

/** Estimated 1RMs are shown to the nearest half kilo: more precision than that is false. */
fun halfKg(kg: Double): Double = (kg * 2).roundToLong() / 2.0

fun fmtVolume(kg: Double): String = "%,d kg".format(kg.roundToLong())

// ---------- History tab ----------

@Composable
fun HistoryScreen(nav: Nav) {
    var tab by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Workouts", "Exercises").forEachIndexed { i, label ->
                if (i == tab) Button(onClick = { tab = i }, modifier = Modifier.weight(1f)) { Text(label) }
                else OutlinedButton(onClick = { tab = i }, modifier = Modifier.weight(1f)) { Text(label) }
            }
        }
        if (tab == 0) WorkoutList(nav) else ExerciseList(nav, showTitle = false)
    }
}

@Composable
private fun WorkoutList(nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val summaries by dao.workoutSummaries().collectAsState(initial = emptyList())
    val allSets by dao.allCompletedSets().collectAsState(initial = emptyList())
    var exercises by remember { mutableStateOf<Map<Long, Exercise>>(emptyMap()) }
    LaunchedEffect(allSets.size) { exercises = dao.allExercises().associateBy { it.id } }
    val setsByWorkout = allSets.groupBy { it.set.workoutId }
    if (summaries.isEmpty()) {
        Muted("No finished workouts yet. Start one from the Train tab, or import your Strong history in More → Backup & import.", Modifier.padding(16.dp))
        return
    }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(summaries, key = { it.workout.id }) { s ->
            val w = s.workout
            SectionCard(onClick = { nav.go(Screen.WorkoutDetail(w.id)) }) {
                Text(w.name, style = MaterialTheme.typography.titleLarge)
                val dur = s.minutes.toLong()
                Muted(
                    "${fmtDateTime(w.startedAt)} · ${fmtMinutes(dur)}" +
                        (s.volume?.takeIf { it > 0 }?.let { " · ${fmtVolume(it)}" } ?: "") +
                        (w.rpe?.let { " · RPE $it" } ?: "")
                )
                val groups = setsByWorkout[w.id].orEmpty().groupBy { it.set.exerciseOrder }.toSortedMap().values
                if (groups.isNotEmpty()) {
                    Gap(8)
                    Row {
                        Text("Exercise", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Best set", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    groups.take(6).forEach { g ->
                        val ex = exercises[g.first().set.exerciseId]
                        val type = ex?.type ?: ExerciseType.WEIGHT_REPS
                        val working = g.filter { !it.set.isWarmup }.ifEmpty { g }
                        val best = working.maxByOrNull { setScore(type, it.set, bodyKg) }
                        Row {
                            Text("${working.size} × ${ex?.name ?: "…"}", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (best != null) Text(describeSet(type, best.set), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (groups.size > 6) Muted("+ ${groups.size - 6} more")
                }
            }
        }
    }
}

@Composable
fun WorkoutDetailScreen(workoutId: Long, nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val workout by dao.workoutFlow(workoutId).collectAsState(initial = null)
    val sets by dao.setsFlow(workoutId).collectAsState(initial = emptyList())
    val summaries by dao.workoutSummaries().collectAsState(initial = emptyList())
    var exercises by remember { mutableStateOf<Map<Long, Exercise>>(emptyMap()) }
    var bestBefore by remember { mutableStateOf<Map<Long, Double>>(emptyMap()) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(sets, workout, bodyKg) {
        val w = workout ?: return@LaunchedEffect
        exercises = dao.allExercises().associateBy { it.id }
        bestBefore = sets.map { it.exerciseId }.distinct().associateWith { exId ->
            val type = exercises[exId]?.type ?: ExerciseType.WEIGHT_REPS
            dao.history(exId, workoutId).filter { it.startedAt < w.startedAt && !it.set.isWarmup }
                .maxOfOrNull { setScore(type, it.set, bodyKg) } ?: -1.0
        }
    }
    Scaffold(topBar = {
        AppTopBar(workout?.name ?: "Workout", onBack = { nav.back() }) {
            DangerTextButton("Delete") { confirmDelete = true }
        }
    }) { padding ->
        val w = workout
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (w != null) {
                val done = sets.filter { it.completed }
                val minutes = TrainingLoad.minutes(w.startedAt, w.endedAt ?: System.currentTimeMillis(), done.mapNotNull { it.completedAt }.maxOrNull().takeIf { w.endedAt != null })
                val volume = done.sumOf { setVolume(exercises[it.exerciseId]?.type ?: ExerciseType.WEIGHT_REPS, it) }
                val prs = done.filter { !it.isWarmup }.groupBy { it.exerciseId }.mapNotNull { (exId, g) ->
                    val type = exercises[exId]?.type ?: ExerciseType.WEIGHT_REPS
                    val bar = bestBefore[exId] ?: -1.0
                    val best = g.maxOf { setScore(type, it, bodyKg) }
                    if (bar > 0 && best > bar) Triple(exId, bar, best) else null
                }
                // Same session last time, to say honestly whether today moved.
                val lastTime = summaries.map { it.workout }
                    .filter { it.id != w.id && it.templateId != null && it.templateId == w.templateId && it.startedAt < w.startedAt && it.endedAt != null }
                    .maxByOrNull { it.startedAt }
                    ?.let { lt -> summaries.firstOrNull { it.workout.id == lt.id }?.volume }
                item {
                    Column(Modifier.padding(horizontal = 4.dp)) {
                        Muted(fmtDateTime(w.startedAt) + " · " + fmtMinutes(minutes.toLong()))
                        w.rpe?.let { Muted("Session RPE $it · load ${it * minutes}") }
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().bentoSurface(MaterialTheme.colorScheme.primary, glowAlpha = 0.22f).padding(20.dp)) {
                        CardLabel("Total lifted")
                        Gap(8)
                        CountUp(volume, { "%,d".format(it.roundToLong()) }, MaterialTheme.typography.displayLarge, from = 0.0)
                        val today = w.startedAt.toLocalDate() == java.time.LocalDate.now()
                        val change = lastTime?.takeIf { it > 0 }?.let { ((volume - it) / it * 100).roundToInt() }
                        Muted(
                            (if (today) "kg borne today" else "kg borne") + when {
                                change == null -> ""
                                change > 0 -> " · ▲ $change% on last time"
                                change < 0 -> " · ${-change}% less than last time"
                                else -> " · same as last time"
                            },
                        )
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SummaryTile("Sets", done.size.toString(), Modifier.weight(1f))
                        SummaryTile("PRs", prs.size.toString(), Modifier.weight(1f)) { if (prs.isNotEmpty()) Trophy(18.dp) }
                    }
                }
                if (prs.isNotEmpty()) item {
                    SectionCard("What moved") {
                        prs.forEach { (exId, bar, best) ->
                            val ex = exercises[exId]
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Text(ex?.name ?: "…", Modifier.weight(1f))
                                Text(
                                    if (ex?.type == ExerciseType.WEIGHT_REPS) "est. 1RM ${Calc.fmt(halfKg(bar))} → ${Calc.fmt(halfKg(best))} kg" else "${scoreText(ex?.type.orEmpty(), bar)} → ${scoreText(ex?.type.orEmpty(), best)}",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                if (w.notes.isNotBlank() || w.endedAt == null) item {
                    SectionCard {
                        if (w.notes.isNotBlank()) Text(w.notes)
                        if (w.endedAt == null) {
                            if (w.notes.isNotBlank()) Gap(8)
                            BigButton("Resume workout", onClick = { nav.replace(Screen.Workout(w.id)) })
                        }
                    }
                }
            }
            val groups = sets.filter { it.completed }.groupBy { it.exerciseOrder }.toSortedMap()
            items(groups.values.toList()) { group ->
                val ex = exercises[group.first().exerciseId]
                val type = ex?.type ?: ExerciseType.WEIGHT_REPS
                val prBar = ex?.let { bestBefore[it.id] } ?: -1.0
                val bestHere = group.filter { !it.isWarmup }.maxByOrNull { setScore(type, it, bodyKg) }
                SectionCard(ex?.name ?: "…", onClick = ex?.let { { nav.go(Screen.ExerciseDetail(it.id)) } }) {
                    group.sortedBy { it.setIndex }.forEachIndexed { i, s ->
                        val isPr = s == bestHere && prBar > 0 && setScore(type, s, bodyKg) > prBar
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${if (s.isWarmup) "W" else (i + 1).toString()}  ", fontWeight = FontWeight.Bold)
                            Text(describeSet(type, s), Modifier.weight(1f))
                            if (isPr) Trophy(16.dp)
                        }
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        ConfirmDialog("Delete workout?", "This permanently deletes this workout and its sets.", onConfirm = {
            scope.launch {
                withContext(NonCancellable) { Actions.deleteWorkout(workoutId) }
                nav.back()
            }
        }, onDismiss = { confirmDelete = false })
    }
}

@Composable
private fun SummaryTile(label: String, value: String, modifier: Modifier, mark: @Composable () -> Unit = {}) {
    Column(modifier.bentoSurface(glowFor(label)).padding(16.dp)) {
        CardLabel(label)
        Gap(6)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigNumber(value, MaterialTheme.typography.displaySmall)
            mark()
        }
    }
}

// ---------- Exercise library ----------

@Composable
fun ExercisesScreen(nav: Nav) {
    Scaffold(topBar = { AppTopBar("Exercise library", onBack = { nav.back() }) }) { padding ->
        Column(Modifier.padding(padding)) { ExerciseList(nav, showTitle = false) }
    }
}

@Composable
private fun ExerciseList(nav: Nav, showTitle: Boolean) {
    val exercises by Graph.dao.exercises().collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    val filtered = exercises.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (showTitle) item { Text("Exercises", style = MaterialTheme.typography.headlineMedium) }
        item { TextInput(query, { query = it }, "Search exercises") }
        item { BigButton("+ New custom exercise", onClick = { nav.go(Screen.ExerciseEdit(null)) }, secondary = true) }
        items(filtered, key = { it.id }) { e ->
            Column(Modifier.fillMaxWidth().clickable { nav.go(Screen.ExerciseDetail(e.id)) }.padding(vertical = 10.dp)) {
                Text(e.name, style = MaterialTheme.typography.bodyLarge)
                Muted(ExerciseType.label(e.type) + if (e.isCustom) " · custom" else "")
            }
        }
    }
}

@Composable
fun ExerciseDetailScreen(exerciseId: Long, nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val exercise by dao.exerciseFlow(exerciseId).collectAsState(initial = null)
    val history by dao.historyFlow(exerciseId).collectAsState(initial = emptyList())
    val ex = exercise
    Scaffold(topBar = {
        AppTopBar(ex?.name ?: "Exercise", onBack = { nav.back() }) {
            TextButton(onClick = { nav.go(Screen.ExerciseEdit(exerciseId)) }) { Text("Edit") }
        }
    }) { padding ->
        if (ex == null) return@Scaffold
        val type = ex.type
        val bySession = history.groupBy { it.set.workoutId }
        val points = bySession.values.mapNotNull { sets ->
            val best = sets.filter { !it.set.isWarmup }.maxOfOrNull { setScore(type, it.set, bodyKg) } ?: return@mapNotNull null
            if (best <= 0) null else (sets.first().startedAt.toLocalDate().toEpochDay().toFloat() to best.toFloat())
        }
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard("Personal records") {
                    val prs = personalRecords(type, history, bodyKg)
                    if (prs.isEmpty()) Muted("No completed sets yet.")
                    prs.forEachIndexed { i, pr ->
                        // Stacked, so long labels and values never squeeze each other.
                        if (i > 0) Gap(10)
                        Muted(pr.label)
                        Text("${pr.value} · ${fmtDate(pr.date)}", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item {
                SectionCard("Progress") {
                    Muted(scoreLabel(type) + ", best set per session")
                    Gap(4)
                    LineChart(listOf(points), listOf(MaterialTheme.colorScheme.primary))
                }
            }
            item { Text("History", style = MaterialTheme.typography.titleMedium) }
            items(bySession.entries.toList(), key = { it.key }) { (wid, sets) ->
                SectionCard(onClick = { nav.go(Screen.WorkoutDetail(wid)) }) {
                    Text("${fmtDate(sets.first().startedAt)} · ${sets.first().workoutName}", style = MaterialTheme.typography.titleSmall)
                    Muted(sets.joinToString("   ") { (if (it.set.isWarmup) "W " else "") + describeSet(type, it.set) })
                }
            }
        }
    }
}

@Composable
fun ExerciseEditScreen(exerciseId: Long?, nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf(exerciseId == null) }
    var original by remember { mutableStateOf<Exercise?>(null) }
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(ExerciseType.WEIGHT_REPS) }
    var equipment by remember { mutableStateOf(setOf<String>()) }
    var muscles by remember { mutableStateOf(setOf<String>()) }
    var secondary by remember { mutableStateOf(setOf<String>()) }
    var rest by remember { mutableStateOf("120") }
    var barId by remember { mutableStateOf<Long?>(null) }
    var archived by remember { mutableStateOf(false) }
    var alts by remember { mutableStateOf<List<Exercise>>(emptyList()) }
    var pickingAlt by remember { mutableStateOf(false) }
    var pickingJoin by remember { mutableStateOf(false) }
    // The exercise about to be joined into this one, and how many sets it brings.
    var joining by remember { mutableStateOf<Pair<Exercise, Int>?>(null) }
    var joined by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    val bars by dao.bars().collectAsState(initial = emptyList())

    LaunchedEffect(exerciseId) {
        if (exerciseId != null) {
            dao.exercise(exerciseId)?.let { e ->
                original = e; name = e.name; type = e.type; equipment = Calc.tags(e.equipment)
                muscles = Calc.tags(e.muscles); secondary = Calc.tags(e.secondaryMuscles)
                rest = e.restSeconds.toString(); barId = e.barId; archived = e.archived
            }
            alts = dao.alternatives(exerciseId)
            loaded = true
        }
    }

    Scaffold(topBar = { AppTopBar(if (exerciseId == null) "New exercise" else "Edit exercise", onBack = { nav.back() }) }) { padding ->
        if (!loaded) return@Scaffold
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { TextInput(name, { name = it }, "Name") }
            item {
                SectionCard("Type") {
                    ExerciseType.all.forEach { t ->
                        Row(Modifier.fillMaxWidth().clickable { type = t }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = type == t, onClick = { type = t })
                            Text(ExerciseType.label(t))
                        }
                    }
                }
            }
            item {
                SectionCard("Equipment needed") {
                    ChipGroup(Equipment.all, equipment, Equipment::label) { tag ->
                        equipment = if (tag in equipment) equipment - tag else equipment + tag
                    }
                    Muted("Used to swap exercises automatically at venues that lack this equipment.")
                }
            }
            item {
                SectionCard("Muscles worked") {
                    Text("Main", style = MaterialTheme.typography.labelLarge)
                    ChipGroup(Muscles.all, muscles, Muscles::label) { m ->
                        muscles = if (m in muscles) muscles - m else muscles + m
                        secondary = secondary - m
                    }
                    Gap(8)
                    Text("Also works", style = MaterialTheme.typography.labelLarge)
                    ChipGroup(Muscles.all, secondary, Muscles::label) { m ->
                        secondary = if (m in secondary) secondary - m else secondary + m
                        muscles = muscles - m
                    }
                    TextButton(enabled = name.isNotBlank(), onClick = {
                        MuscleData.lookup(name)?.let { muscles = it.primary.toSet(); secondary = it.secondary.toSet() }
                    }) { Text("Suggest from name") }
                    Muted("Used to count weekly hard sets per muscle. Main = 1 set, also works = ½ set.")
                }
            }
            item { NumberField(rest, { rest = it }, "Rest timer (seconds)", Modifier.fillMaxWidth(), decimal = false) }
            item {
                SectionCard("Bar for plate calculator") {
                    ChipGroup(listOf("none") + bars.map { it.id.toString() }, setOf(barId?.toString() ?: "none"),
                        { id -> if (id == "none") "None" else bars.firstOrNull { it.id.toString() == id }?.let { "${it.name} (${Calc.fmt(it.weightKg)} kg)" } ?: id }) { id ->
                        barId = id.toLongOrNull()
                    }
                }
            }
            if (exerciseId != null) item {
                SectionCard("Alternatives (for swaps and venues)") {
                    alts.forEach { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.name, Modifier.weight(1f))
                            DangerTextButton("Remove") {
                                scope.launch { dao.deleteAlt(exerciseId, a.id); alts = dao.alternatives(exerciseId) }
                            }
                        }
                    }
                    TextButton(onClick = { pickingAlt = true }) { Text("+ Add alternative") }
                }
            }
            if (exerciseId != null) item {
                SectionCard("Same exercise, two names?") {
                    Muted("Brings the other one's sets, records and templates here, so its history isn't split.")
                    TextButton(onClick = { pickingJoin = true }) { Text("Join another exercise into this one") }
                    joined?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                }
            }
            if (exerciseId != null) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hide from library (keeps history)", Modifier.weight(1f))
                    Switch(checked = archived, onCheckedChange = { archived = it })
                }
            }
            error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            item {
                BigButton("Save", enabled = name.isNotBlank(), onClick = {
                    scope.launch {
                        val restSec = rest.toIntOrNull() ?: 120
                        try {
                            val o = original
                            if (o == null) {
                                // New exercise with no muscles picked: fill them in from the name if we know it.
                                val guess = if (muscles.isEmpty() && secondary.isEmpty()) MuscleData.lookup(name) else null
                                dao.insertExercise(
                                    Exercise(
                                        name = name.trim(), type = type, equipment = equipment.joinToString(","), restSeconds = restSec, barId = barId, isCustom = true,
                                        muscles = guess?.primary?.joinToString(",") ?: muscles.joinToString(","),
                                        secondaryMuscles = guess?.secondary?.joinToString(",") ?: secondary.joinToString(","),
                                    )
                                )
                            } else {
                                dao.updateExercise(
                                    o.copy(
                                        name = name.trim(), type = type, equipment = equipment.joinToString(","), restSeconds = restSec, barId = barId, archived = archived,
                                        muscles = muscles.joinToString(","), secondaryMuscles = secondary.joinToString(","),
                                    )
                                )
                            }
                            nav.back()
                        } catch (e: Exception) {
                            error = "Couldn't save: an exercise with that name probably exists already."
                        }
                    }
                })
            }
        }
    }
    if (pickingJoin && exerciseId != null) {
        ExercisePickerDialog("Join which exercise?", onDismiss = { pickingJoin = false }, onPick = { e ->
            pickingJoin = false
            if (e.id != exerciseId) scope.launch { joining = e to dao.countSets(e.id) }
        })
    }
    joining?.let { (other, count) ->
        val here = original
        ConfirmDialog(
            "Join ${other.name}?",
            "Its ${if (count == 1) "1 set moves" else "$count sets move"} to ${here?.name}, along with its place in your templates, and the name ${other.name} goes. No set is lost." +
                if (here != null && other.type != here.type) " They're logged differently, so its sets will count as \u201c${ExerciseType.label(here.type)}\u201d." else "",
            confirm = "Join",
            onConfirm = {
                joining = null
                scope.launch {
                    joined = try {
                        withContext(Dispatchers.IO + NonCancellable) { DataIO.backupBeforeTidy(context); ExerciseTidy.join(exerciseId!!, other.id) }
                        alts = dao.alternatives(exerciseId!!)
                        dao.exercise(exerciseId)?.let { e ->
                            original = e
                            muscles = Calc.tags(e.muscles); secondary = Calc.tags(e.secondaryMuscles)
                            equipment = Calc.tags(e.equipment); barId = e.barId; archived = e.archived
                        }
                        "${other.name} is part of this one now."
                    } catch (e: Exception) {
                        com.muir.bear.ErrorLog.log("DATA", "Couldn't join exercises", e)
                        "Couldn't join them, so nothing was changed."
                    }
                }
            },
            onDismiss = { joining = null },
        )
    }
    if (pickingAlt && exerciseId != null) {
        ExercisePickerDialog("Add alternative", onDismiss = { pickingAlt = false }, onPick = { a ->
            pickingAlt = false
            scope.launch {
                dao.insertAlt(ExerciseAlt(exerciseId, a.id, alts.size))
                alts = dao.alternatives(exerciseId)
            }
        })
    }
}

@Composable
fun ChipGroup(options: List<String>, selected: Set<String>, label: (String) -> String, onToggle: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            FilterChip(selected = o in selected, onClick = { onToggle(o) }, label = { Text(label(o)) })
        }
    }
}
