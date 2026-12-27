@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.domain.bodyKg
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.TextButton
import com.muir.bear.data.Prefs
import com.muir.bear.data.get
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.setScore
import com.muir.bear.domain.describeSet
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muir.bear.ErrorLog
import com.muir.bear.Graph
import com.muir.bear.data.SessionType
import com.muir.bear.data.TemplateKind
import com.muir.bear.domain.BlockReport
import com.muir.bear.domain.SleepNights
import com.muir.bear.domain.Calc
import com.muir.bear.domain.ProgramReview
import com.muir.bear.io.DataIO
import com.muir.bear.domain.HrvTrend
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.Strength
import com.muir.bear.domain.TrainingLoad
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.Exercise
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * Training report for a period (this block, or the last 4/6/8/12 weeks), as text to share with
 * Claude when planning the next block. See domain/BlockReport for what goes in.
 */
@Composable
fun ReportScreen(nav: Nav) {
    val dao = Graph.dao
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val blockStart = Prefs.PROGRAM_START.state()
    val workouts by dao.workoutSummaries().collectAsState(initial = emptyList())
    val block = ProgramReview.status(blockStart, workouts.lastOrNull()?.workout?.startedAt?.toLocalDate()?.toEpochDay(), today(), null, null)

    // Period: 0 = this block, otherwise a number of weeks back from today.
    var weeks by remember { mutableStateOf(0) }
    var ask by remember { mutableStateOf(true) }
    var result by remember { mutableStateOf<Pair<String, BlockReport.Highlights?>?>(null) }
    var showText by remember { mutableStateOf(false) }
    val end = LocalDate.now()
    val start = if (weeks == 0) block?.let { LocalDate.ofEpochDay(it.startDay) } ?: end.minusWeeks(6).plusDays(1) else end.minusWeeks(weeks.toLong()).plusDays(1)
    LaunchedEffect(start, ask) {
        result = null
        result = try {
            withContext(Dispatchers.IO) {
                val input = reportInput(start, end, ask)
                BlockReport.build(input) to BlockReport.highlights(input)
            }
        } catch (e: CancellationException) {
            // The period changed (e.g. the block start loaded) or the screen closed: a newer run takes over.
            throw e
        } catch (e: Exception) {
            ErrorLog.log("REPORT", "Couldn't build the report", e); "Couldn't build the report: ${e.message}" to null
        }
    }
    val text = result?.first
    val fileName = "bear-report-$start-to-$end.md"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        val t = text
        if (uri != null && t != null) scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { DataIO.writeToUri(context, uri, t) } }
                .onFailure { ErrorLog.log("REPORT", "Save failed", it) }.isSuccess
            Toast.makeText(context, if (ok) "Saved" else "Couldn't save", Toast.LENGTH_SHORT).show()
        }
    }

    LogScaffold("Training report", nav) {
        item {
            // One row of periods; the dates underneath say exactly what's included.
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val options = listOf(0 to (if (block != null) "Block" else "6 wk")) + listOf(4, 6, 8, 12).map { it to "$it wk" }
                options.forEach { (w, label) ->
                    FilterChip(selected = weeks == w, onClick = { weeks = w }, label = { Text(label, maxLines = 1) })
                }
            }
            Muted("${fmtDay(start.toEpochDay())} – ${fmtDay(end.toEpochDay())}" + if (weeks == 0 && block != null) " · week ${block.weeksDone + 1} of this block" else "")
        }
        item {
            SectionCard("At a glance") {
                val h = result?.second
                if (result == null) Muted("Putting it together…")
                else if (h == null) Muted(text.orEmpty())
                else {
                    Row {
                        GlanceNumber("%.1f".format(h.sessionsPerWeek), "sessions a week", Modifier.weight(1f))
                        GlanceNumber(
                            h.bestGain?.let { "+${it.second}%" } ?: "–",
                            h.bestGain?.first ?: "no gain to show yet",
                            Modifier.weight(1f),
                            accent = h.bestGain != null,
                        )
                    }
                    Gap(10)
                    StatLine("Stalled", h.stalled?.let { "${it.first}, ${it.second} sessions" } ?: "Nothing")
                    StatLine("Sleep", h.sleepHours?.let { "%.1f h a night".format(it) } ?: "Not logged")
                    StatLine("Sessions", "${h.sessions} in ${"%.1f".format(h.weeks)} weeks")
                }
            }
        }
        val h = result?.second
        // One week is one bar, which says nothing.
        if (h != null && h.sessions > 0 && h.weeks > 1) item {
            SectionCard("Load by week") {
                val activities by dao.activities().collectAsState(initial = emptyList())
                val loads = trainingLoads(workouts.filter { it.workout.endedAt != null }, activities)
                val first = Calc.mondayOf(start)
                val weeks = generateSequence(first) { it.plusWeeks(1) }.takeWhile { it <= end }.toList()
                BarChart(
                    weeks.map { w -> loads.filter { it.first in maxOf(w.toEpochDay(), start.toEpochDay())..w.toEpochDay() + 6 }.sumOf { it.second }.toFloat() },
                    weeks.map { "${it.dayOfMonth}/${it.monthValue}" }, value = { "%,d".format(it.roundToInt()) }, name = { "Week of ${fmtDay(weeks[it].toEpochDay())}" },
                    soFar = true, replay = start, empty = "No rated sessions in this time.",
                )
            }
        }
        if (h != null && h.main.isNotEmpty()) item {
            SectionCard("Main lifts") {
                val up = h.main.count { it.verdict == LiftTrend.Verdict.UP }
                Row(verticalAlignment = Alignment.Bottom) {
                    BigNumber("$up", MaterialTheme.typography.displaySmall)
                    FinePrint(" of ${h.main.size} moved up", Modifier.padding(bottom = 6.dp))
                }
                Gap(4)
                h.main.forEach { l -> ReportLift(l, start, end) }
                Gap(4)
                FinePrint("An arrow means more than its usual ups and downs.")
            }
        }
        if (h != null && h.pushed.isNotEmpty()) item {
            SectionCard("Muscles pushed") {
                h.pushed.forEach { p ->
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Bottom) {
                        Text(Muscles.label(p.muscle), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        BigNumber("%.1f".format(p.perWeek), MaterialTheme.typography.titleLarge)
                        FinePrint(" of ${p.target}", Modifier.padding(bottom = 2.dp))
                    }
                    GoalBar((p.perWeek / p.target).toFloat())
                }
                Gap(4)
                FinePrint("Hard sets a week, on average.")
            }
        }
        if (h != null && h.lifts.isNotEmpty()) item {
            SectionCard(if (h.main.isEmpty()) "Lifts" else "Other lifts") {
                h.lifts.take(if (h.main.isEmpty()) 8 else 5).forEach { l -> ReportLift(l, start, end) }
                Gap(4)
                FinePrint("Change over this time, for the exercises you did most.")
            }
        }
        item {
            val t = text
            BigButton("Share report", enabled = t != null, onClick = {
                if (t != null) {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Bear training report, $start to $end")
                        putExtra(Intent.EXTRA_TEXT, t)
                    }
                    context.startActivity(Intent.createChooser(send, "Share report"))
                }
            })
            Gap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("Copy", enabled = t != null, secondary = true, modifier = Modifier.weight(1f), onClick = {
                    if (t != null) {
                        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Bear training report", t))
                        Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                    }
                })
                BigButton("Save file…", enabled = t != null, secondary = true, modifier = Modifier.weight(1f), onClick = { save.launch(fileName) })
            }
            Gap(4)
            Muted("Share it to the Claude app to review this block and plan the next one.")
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("Ask for the next block")
                    Muted("Ends with a request to plan the next block, in a format Bear can import.")
                }
                Switch(checked = ask, onCheckedChange = { ask = it })
            }
        }
        item {
            TextButton(onClick = { showText = !showText }, enabled = text != null) {
                Text(if (showText) "Hide report text" else "Show report text ›")
            }
            if (showText && text != null) {
                SectionCard {
                    SelectionContainer {
                        Text(text, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 15.sp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportLift(l: BlockReport.LiftChange, start: LocalDate, end: LocalDate) {
    val n = l.points.size
    LiftRow(
        l.name, if (n == 0) "Not done" else (if (n == 1) "1 session" else "$n sessions") + if (l.verdict == LiftTrend.Verdict.NEW) "" else ", " + BlockReport.moved(l.verdict),
        l.pct?.let(BlockReport::signed) ?: "–", l.points, start.toEpochDay(), end.toEpochDay(), up = l.verdict == LiftTrend.Verdict.UP,
    )
}

/** A big number with a small label under it. */
@Composable
private fun GlanceNumber(value: String, label: String, modifier: Modifier = Modifier, accent: Boolean = false) {
    Column(modifier) {
        BigNumber(value, MaterialTheme.typography.headlineMedium, color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        Muted(label)
    }
}

/** The report's text for [start]..[end]. */
suspend fun buildReport(start: LocalDate, end: LocalDate, askForNextBlock: Boolean): String =
    BlockReport.build(reportInput(start, end, askForNextBlock))

/** Gathers everything for [start]..[end] from the database (shared by the text and the summary). */
suspend fun reportInput(start: LocalDate, end: LocalDate, askForNextBlock: Boolean): BlockReport.Input {
    val dao = Graph.dao
    val exercises = dao.allExercises().associateBy { it.id }
    val inRange = { day: LocalDate -> day in start..end }

    // The program: strength templates in order, plus activity days.
    val templateExercises = dao.allTemplateExercises().groupBy { it.templateId }
    val plans = dao.allTemplates().sortedBy { it.sortOrder }.map { t ->
        BlockReport.Plan(
            name = t.name,
            notes = t.notes,
            activity = t.kind == TemplateKind.ACTIVITY,
            items = templateExercises[t.id].orEmpty().sortedBy { it.position }.mapNotNull { te ->
                val e = exercises[te.exerciseId] ?: return@mapNotNull null
                BlockReport.PlanItem(e.name, te.sets, te.target, e.restSeconds, te.superset, te.warmup)
            },
        )
    }

    // Finished strength workouts in the period, with their ticked sets.
    val zone = java.time.ZoneId.systemDefault()
    val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
    val to = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val workouts = dao.finishedWorkoutsBetween(from, to)
    val setsByWorkout = dao.completedSetsBetween(from, to).groupBy { it.workoutId }
    // Lifts rated in every session of the period are compared with the reps left counted; the rest on reps alone.
    val rated = setsByWorkout.values.flatten().filter { !it.isWarmup && exercises[it.exerciseId]?.type == ExerciseType.WEIGHT_REPS }
        .groupBy { it.exerciseId }.filterValues { l -> l.groupBy { it.workoutId }.values.all { s -> s.any { it.rpe != null } } }.keys
    val bodyKg = bodyKg(dao.allBodyweights().asReversed().map { it.kg })
    fun score(e: Exercise, s: WorkoutSet) =
        if (e.id in rated) Strength.e1rm(s.weightKg ?: 0.0, s.reps ?: 0, s.rpe) else setScore(e.type, s, bodyKg)
    val sessions = workouts.sortedBy { it.startedAt }.map { w ->
        val done = setsByWorkout[w.id].orEmpty().sortedWith(compareBy({ it.exerciseOrder }, { it.setIndex }))
            .groupBy { it.exerciseOrder to it.exerciseId }
            .mapNotNull { (key, sets) ->
                val e = exercises[key.second] ?: return@mapNotNull null
                BlockReport.DoneExercise(
                    name = e.name,
                    type = e.type,
                    muscles = Calc.tags(e.muscles).toList(),
                    secondary = Calc.tags(e.secondaryMuscles).toList(),
                    sets = sets.map { s -> BlockReport.DoneSet(describeSet(e.type, s), score(e, s), s.rpe, s.isWarmup, s.kind) },
                )
            }
        BlockReport.Session(
            day = w.startedAt.toLocalDate(),
            name = w.name,
            minutes = w.endedAt?.let { end -> TrainingLoad.minutes(w.startedAt, end, setsByWorkout[w.id].orEmpty().mapNotNull { it.completedAt }.maxOrNull()) },
            rpe = w.rpe,
            notes = w.notes,
            exercises = done,
        )
    }

    val other = dao.allActivities().filter { inRange(it.startedAt.toLocalDate()) }.map { a ->
        val extra = listOfNotNull(
            a.steps.takeIf { it > 0 }?.let { "$it steps" },
            a.floors.takeIf { it > 0 }?.let { "$it floors" },
            a.notes.trim().takeIf { it.isNotEmpty() },
        ).joinToString(" · ")
        BlockReport.Other(a.startedAt.toLocalDate(), activityTitle(a), a.durationMin, a.rpe, extra)
    } + dao.allSaunas().filter { inRange(it.at.toLocalDate()) }.map { s ->
        val cold = if (s.coldContrast) " + cold ${s.coldMinutes} min" else ""
        BlockReport.Other(s.at.toLocalDate(), SessionType.label(SessionType.SAUNA), s.rounds * s.minutesPerRound, null, "${s.rounds} × ${s.minutesPerRound} min at ${s.tempC} °C$cold")
    }

    val sleep = SleepNights.of(dao.allSleeps(), ZoneId.systemDefault()).map { LocalDate.ofEpochDay(it.day) to it.hours }
    val proteins = dao.allProteins().groupBy { LocalDate.ofEpochDay(it.day) }.map { (d, l) -> d to l.sumOf { it.grams } }

    return BlockReport.Input(
            start = start,
            end = end,
            plans = plans,
            sessions = sessions,
            other = other,
            sleepHours = sleep,
            hrv = HrvTrend.daily(dao.allHrv().map { it.forTrend() }).map { (day, ln) -> LocalDate.ofEpochDay(day) to kotlin.math.exp(ln) }.sortedBy { it.first },
            bodyweight = dao.allBodyweights().map { LocalDate.ofEpochDay(it.day) to it.kg },
            bodyweightTarget = dao.get(Prefs.BODYWEIGHT_TARGET),
            checkIns = dao.allCheckIns().map { BlockReport.CheckIn(LocalDate.ofEpochDay(it.day), it.sleep, it.soreness, it.energy) },
            niggles = dao.allNiggles().map {
                BlockReport.Niggle(it.at.toLocalDate(), (if (it.side == "Centre") "" else it.side + " ") + it.region.lowercase(), it.severity, it.notes)
            },
            steps = dao.dailySteps().first().map { LocalDate.ofEpochDay(it.day) to it.steps },
            proteinPerDay = proteins,
            proteinTarget = dao.get(Prefs.PROTEIN_MIN),
            sessionsPerMonthTarget = dao.get(Prefs.MONTHLY_SESSION_TARGET),
            mainLifts = dao.get(Prefs.MAIN_LIFTS).mapNotNull { exercises[it]?.name },
            push = dao.get(Prefs.PUSH_MUSCLES),
            pushTarget = dao.get(Prefs.PUSH_SETS),
            blocks = workouts.associateBy { it.id }.let { byId ->
                setsByWorkout.values.flatten().filter { it.workoutId in byId }.groupBy { it.exerciseId }.mapNotNull { (id, sets) ->
                    val e = exercises[id] ?: return@mapNotNull null
                    e.name to LiftTrend.block(e.type, sets.map { SetWithTime(it, byId.getValue(it.workoutId).startedAt, "") }, start.toEpochDay() - 1, bodyKg) { it.toLocalDate().toEpochDay() }
                }.toMap()
            },
            askForNextBlock = askForNextBlock,
    )
}
