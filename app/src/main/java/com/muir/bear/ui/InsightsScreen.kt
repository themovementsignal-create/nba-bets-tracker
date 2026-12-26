package com.muir.bear.ui

import com.muir.bear.data.Prefs
import com.muir.bear.data.isWarmup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Activity
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SessionType
import com.muir.bear.data.Settings
import com.muir.bear.data.Workout
import com.muir.bear.data.WorkoutSummary
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.HrvTrend
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Insights
import com.muir.bear.domain.SleepNights
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.Strength
import com.muir.bear.domain.TrainingLoad
import com.muir.bear.domain.asLift
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.Readiness
import com.muir.bear.ui.theme.BearColors
import com.muir.bear.ui.theme.numerals
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** Training load per session (session RPE × minutes) from finished workouts and conditioning sessions. */
fun trainingLoads(finished: List<WorkoutSummary>, activities: List<Activity>): List<Pair<Long, Double>> = TrainingLoad.daily(
    finished.filter { it.workout.endedAt != null }
        .map { TrainingLoad.Session(it.workout.startedAt.toLocalDate().toEpochDay(), it.minutes, it.workout.rpe) } +
        activities.filter { it.type == SessionType.BASKETBALL || it.type == SessionType.CONDITIONING }
            .map { TrainingLoad.Session(it.startedAt.toLocalDate().toEpochDay(), it.durationMin, it.rpe) },
)

/** Every ticked set of a finished workout, with the muscles it worked: what "hard sets" are counted from, on every screen. */
fun volumeSets(sets: List<WorkoutSet>, exercises: Map<Long, Exercise>, workouts: Map<Long, Workout>): List<Insights.SetForVolume> =
    sets.mapNotNull { s ->
        val w = workouts[s.workoutId] ?: return@mapNotNull null
        val e = exercises[s.exerciseId] ?: return@mapNotNull null
        if (!s.completed || w.endedAt == null) return@mapNotNull null
        Insights.SetForVolume(
            w.startedAt.toLocalDate().toEpochDay(), Calc.tags(e.muscles).toList(), Calc.tags(e.secondaryMuscles).toList(), s.rpe, s.isWarmup,
        )
    }

/** Everything the Insights screen needs from the database, loaded once when it opens. */
private class InsightData(
    val sets: List<WorkoutSet>,
    val exercises: Map<Long, Exercise>,
    val workouts: Map<Long, Workout>,
)

@Composable
fun InsightsScreen(nav: Nav) {
    val dao = Graph.dao
    val summaries by dao.workoutSummaries().collectAsState(initial = emptyList())
    val activities by dao.activities().collectAsState(initial = emptyList())
    val sleeps by dao.sleeps().collectAsState(initial = emptyList())
    val sleepNeed = Prefs.SLEEP_NEED.state()
    val hrv by dao.hrvReadings().collectAsState(initial = emptyList())
    var data by remember { mutableStateOf<InsightData?>(null) }
    LaunchedEffect(Unit) {
        data = InsightData(dao.allSets(), dao.allExercises().associateBy { it.id }, dao.allWorkouts().associateBy { it.id })
    }
    val today = today()

    val zone = ZoneId.systemDefault()
    val nights = remember(sleeps) { SleepNights.of(sleeps, zone) }
    val readings = remember(hrv) { hrv.map { it.forTrend() } }
    val loads = remember(summaries, activities) { trainingLoads(summaries, activities) }
    val loadDays = remember(loads, today) { Insights.fitnessFatigue(loads, today) }

    LogScaffold("Insights", nav) {
        item { WeekDials(Insights.sleepStats(nights, sleepNeed, today), sleepNeed, HrvTrend.status(readings, today), Insights.carriedInto(loadDays, today)) }

        // ---------- HRV ----------
        item {
            SectionCard("HRV", onClick = { nav.go(Screen.Hrv) }) {
                val status = HrvTrend.status(readings, today)
                HrvChart(readings, status, today, tap = false)
                if (readings.size >= 2) {
                    Gap(6)
                    FinePrint(
                        if (status != null) "This week averages ${status.week.roundToInt()} ms. Single mornings jump about, so go by the line."
                        else HrvTrend.morningsNeeded(readings, today).let { "$it more ${if (it == 1) "morning" else "mornings"} and Bear can show your normal range." },
                    )
                }
            }
        }

        // ---------- Sleep ----------
        item {
            SectionCard("Sleep", onClick = { nav.go(Screen.Sleep) }) {
                val days = (13 downTo 0).map { today - it }
                val byDay = nights.associateBy { it.day }
                val shown = days.map { byDay[it] }
                if (shown.all { it == null }) Muted("Track or log a few nights to see this.") else {
                    val initial = days.map { LocalDate.ofEpochDay(it).dayOfWeek.name.take(1) }
                    BarChart(
                        shown.map { it?.hours?.toFloat() ?: 0f }, initial, value = { "%.1f h".format(it) }, name = { fmtDay(days[it]) },
                        line = sleepNeed.toFloat() to "need ${Calc.fmt(sleepNeed)}", tap = false,
                    )
                    Insights.sleepStats(nights, sleepNeed, today)?.let { w ->
                        Gap(10)
                        Figures(listOf(Figure("Average, 7 days", "%.1f h".format(w.avgHours)), Figure("Sleep debt", "%.1f h".format(w.debtHours))))
                    }
                    if (shown.count { it != null } >= 3) {
                        Gap(16)
                        Text("Bed and wake times", style = MaterialTheme.typography.titleSmall)
                        Gap(6)
                        // Hours after noon, so an evening and the morning after it run down the page in order.
                        SpanChart(
                            shown.map { n ->
                                n?.let {
                                    val t = java.time.Instant.ofEpochMilli(it.bedAt).atZone(zone).toLocalTime()
                                    val bed = ((t.hour * 60 + t.minute - 12 * 60 + 1440) % 1440) / 60f
                                    bed..(bed + (it.wakeAt - it.bedAt) / 3_600_000f)
                                }
                            },
                            initial, value = { "${clock(it.start.toDouble())} to ${clock(it.endInclusive.toDouble())}" }, name = { fmtDay(days[it]) },
                            height = 132.dp, flip = true, axis = ::clock, tap = false,
                        )
                        val spread = Insights.sleepStats(nights, sleepNeed, today, 14)
                        if (spread?.bedSpreadMin != null && spread.wakeSpreadMin != null) {
                            Gap(6)
                            FinePrint("Bedtime varies by about ${spread.bedSpreadMin.roundToInt()} min, wake time by ${spread.wakeSpreadMin.roundToInt()}. Under 30 helps recovery.")
                        }
                    }
                    HowItWorks { Muted("Sleep debt is how far the week's total falls short of the ${Calc.fmt(sleepNeed)} h you need; a long night pays back a short one. Set your need in Targets & settings.") }
                }
            }
        }

        // ---------- Training load ----------
        item {
            SectionCard("Fitness and fatigue") {
                val last = loadDays.lastOrNull()
                if (last == null) Muted("Finish a workout with a session RPE to start this.") else {
                    val into = Insights.carriedInto(loadDays, today)
                    val now = into.lastOrNull() ?: last
                    Text(Insights.formLabel(into), style = MaterialTheme.typography.titleMedium)
                    Gap(8)
                    val shown = Insights.settled(loadDays).filter { it.day > today - 84 }
                    TrendChart(
                        listOf(
                            ChartLine(shown.map { it.day.toFloat() to it.fitness.toFloat() }, BearColors.Data, "Fitness, 6 weeks"),
                            ChartLine(shown.map { it.day.toFloat() to it.fatigue.toFloat() }, MaterialTheme.colorScheme.onSurface, "Fatigue, last week or so", LineLook.THIN),
                        ),
                        value = { "%.0f".format(it) }, height = 168.dp, empty = "The lines start once Bear has four weeks of training to go by.",
                    )
                    Gap(12)
                    Figures(listOf(
                        Figure("Fitness", now.fitness.roundToInt().toString()), Figure("Fatigue", now.fatigue.roundToInt().toString()),
                        Figure("Form", "%+d".format(now.fitness.roundToInt() - now.fatigue.roundToInt())),
                    ))
                    Gap(6)
                    FinePrint("As you started today.")
                    HowItWorks { Muted("Load = session RPE × minutes. Fitness is your average over about six weeks, fatigue over about one; form is the gap between them at the start of the day. Banister's model, as used by TrainingPeaks. It only sees load, so trust how you feel over it. A session you didn't rate gets your usual rating.") }
                }
            }
        }
        item {
            SectionCard("Load by week") {
                val weeks = Calc.weekly(loads, LocalDate.now(), weeks = 12)
                val monday = Calc.mondayOf(LocalDate.now()).toEpochDay()
                BarChart(
                    weeks.map { it.value.toFloat() }, weeks.map { "${it.start.dayOfMonth}/${it.start.monthValue}" },
                    value = { "%,d".format(it.roundToInt()) }, name = { "Week of ${fmtDay(weeks[it].start.toEpochDay())}" },
                    line = Insights.usualWeek(loads, monday)?.let { it.toFloat() to "usual" }, soFar = true, height = 128.dp, empty = "Finish a workout with a session RPE to start this.",
                )
            }
        }

        // ---------- Hard sets per muscle ----------
        item {
            SectionCard("Hard sets per muscle") {
                val d = data
                if (d == null) Muted("Loading…") else {
                    val volumeSets = remember(d) { volumeSets(d.sets, d.exercises, d.workouts) }
                    val weekStart = Calc.mondayOf(LocalDate.now()).toEpochDay()
                    val thisWeek = Insights.setsPerMuscle(volumeSets, weekStart, today)
                    val fourWeeks = Insights.setsPerMuscle(volumeSets, weekStart - 28, weekStart - 1).mapValues { it.value / 4 }
                    val muscles = Muscles.all.filter { (thisWeek[it] ?: 0.0) > 0 || (fourWeeks[it] ?: 0.0) > 0 }
                    if (muscles.isEmpty()) Muted("Log some workouts to see this.") else {
                        muscles.forEach { m -> MuscleRow(Muscles.label(m), thisWeek[m] ?: 0.0, fourWeeks[m] ?: 0.0) }
                        Gap(6)
                        FinePrint("Bar: this week. Tick: your average over the 4 weeks before. Shaded: 10 to 20 sets, a good aim. Fewer still builds muscle, more slowly.")
                        // Lifts Bear can't place, so nothing goes missing without saying so.
                        val untagged = d.sets.filter { it.completed && (d.workouts[it.workoutId]?.startedAt ?: 0) > System.currentTimeMillis() - 28 * 86_400_000L }
                            .mapNotNull { d.exercises[it.exerciseId] }.distinct().filter { it.muscles.isBlank() && !Muscles.isNotStrength(it.name) }
                        if (untagged.isNotEmpty()) {
                            Gap(6)
                            FinePrint("Not counted, as Bear doesn't know what they work: ${untagged.joinToString(", ") { it.name }}. Edit the exercise to add its muscles.")
                        }
                        HowItWorks { Muted("Hard sets are working sets at RPE 7+ (or not rated). Main muscle counts 1, a muscle that also works counts ½.") }
                    }
                }
            }
        }

        // ---------- Strength trends ----------
        item {
            SectionCard("Strength trends") {
                val d = data
                if (d == null) Muted("Loading…") else {
                    val lifts = remember(d, today) {
                        liftSummaries(d.sets, d.exercises, d.workouts.filterValues { it.endedAt != null }.mapValues { it.value.startedAt.toLocalDate().toEpochDay() }, today)
                            .filter { it.second.trend != null }.take(8)
                    }
                    if (lifts.isEmpty()) Muted("Lifts done in the last 4 weeks will show here.") else {
                        lifts.forEach { (e, s) -> LiftRow(e.name, s.note, "${s.kg.roundToInt()} kg", s.points, today - LiftTrend.WEEKS * 7, today, s.up) { nav.go(Screen.ExerciseDetail(e.id)) } }
                        Gap(4)
                        FinePrint("Best estimated 1RM in the last 4 weeks, counting the reps you had left. Good to about 5%, so small changes are noise.")
                    }
                }
            }
        }

        // ---------- Resting heart rate ----------
        val rested = hrv.filter { it.at >= System.currentTimeMillis() - 60 * 86_400_000L }.sortedBy { it.at }
        if (rested.size >= 2) item {
            SectionCard("Resting heart rate") {
                TrendChart(listOf(ChartLine(rested.map { it.at.toLocalDate().toEpochDay().toFloat() to it.heartRate.toFloat() }, BearColors.Data)), value = { "%.0f bpm".format(it) }, height = 120.dp)
                Gap(6)
                FinePrint("Drifting up over several days, with HRV drifting down, usually means you need more recovery.")
            }
        }
        item { Muted("Built from what you log. Estimates for spotting trends, not lab measurements.") }
    }
}

/** The clock time [hours] after noon. */
private fun clock(hours: Double): String = ((hours * 60).roundToInt() + 12 * 60).let { "%02d:%02d".format(it / 60 % 24, it % 60) }

/** Every morning as a dot, the week's average as the line, your normal range shaded: 60 days. */
@Composable
internal fun HrvChart(readings: List<HrvTrend.Reading>, status: HrvTrend.Status?, today: Long, tap: Boolean = true) {
    val lines = remember(readings, today) {
        val from = today - 60
        val single = readings.filter { it.day > from }.groupBy { it.day }.toSortedMap().map { (d, r) -> d.toFloat() to r.map { it.rmssdMs }.average().toFloat() }
        single to HrvTrend.weekly(readings).filter { it.first > from }.map { it.first.toFloat() to it.second.toFloat() }
    }
    TrendChart(
        listOf(
            ChartLine(lines.first, MaterialTheme.colorScheme.onSurfaceVariant, "Each morning", LineLook.DOTS),
            ChartLine(lines.second, MaterialTheme.colorScheme.onSurface, "7-day average", LineLook.MAIN),
        ),
        value = { "%.0f ms".format(it) }, tap = tap,
        band = status?.let { ChartBand(it.low.toFloat(), it.high.toFloat(), "Your normal, ${it.low.roundToInt()} to ${it.high.roundToInt()}") },
        empty = "Measure a few mornings in More → Morning HRV to see your trend.",
    )
}

/** The week in three dials: sleep against what you need, HRV against your normal, fatigue against your six-week average. */
@Composable
private fun WeekDials(sleep: Insights.SleepStats?, need: Double, hrv: HrvTrend.Status?, days: List<Insights.LoadDay>) {
    val form = Insights.form(days)
    val ratio = Insights.formRatio(days)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        Dial(
            "Sleep", sleep?.let { "%.1f h".format(it.avgHours) }, if (sleep == null) "Not logged" else "need ${Calc.fmt(need)} h",
            sleep?.let { listOf(RingArc(0f, (it.avgHours / need).toFloat().coerceIn(0.02f, 1f), levelColor(Readiness.sleepLevel(it, need)))) },
        )
        // The green stretch is your normal range; the dot is this week.
        Dial(
            "HRV", hrv?.let { "${it.week.roundToInt()} ms" }, hrv?.let { "normal ${it.low.roundToInt()}–${it.high.roundToInt()}" } ?: "Needs mornings",
            hrv?.let { listOf(RingArc(0.3f, 0.7f, BearColors.Good.copy(alpha = 0.55f))) },
            dot = hrv?.let { (0.3 + 0.4 * (it.week - it.low) / (it.high - it.low)).toFloat().coerceIn(0.02f, 0.98f) },
        )
        // Full circle at one and a half times the average.
        Dial(
            "Fatigue", ratio?.let { "${((1 - it) * 100).roundToInt()} %" }, if (ratio == null) "Needs 4 weeks" else "of your average",
            if (ratio != null && form != null) listOf(RingArc(0f, ((1 - ratio) / 1.5).toFloat().coerceIn(0.02f, 1f), levelColor(Readiness.loadLevel(form)))) else null,
        )
    }
}

@Composable
private fun Dial(label: String, value: String?, note: String, arcs: List<RingArc>?, dot: Float? = null) {
    Column(Modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Ring(arcs.orEmpty(), size = 96.dp, stroke = 5.dp, dot = dot) { BigNumber(value ?: "–", MaterialTheme.typography.headlineSmall, maxLines = 1) }
        Text(label, style = MaterialTheme.typography.titleSmall)
        FinePrint(note)
    }
}

/** Hard sets for one muscle: this week's bar, a tick at the usual, and the range that builds muscle shaded behind. */
@Composable
private fun MuscleRow(name: String, now: Double, usual: Double) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val said = "$name: ${Calc.fmt(Calc.round2(now))} this week, ${"%.1f".format(usual)} in a usual week"
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).semantics(mergeDescendants = true) { contentDescription = said }, verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.width(92.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1)
        Canvas(Modifier.weight(1f).height(14.dp)) {
            fun x(sets: Double) = (sets / 24).toFloat().coerceIn(0f, 1f) * size.width
            val h = 5.dp.toPx()
            val y = (size.height - h) / 2
            val r = CornerRadius(h / 2)
            drawRoundRect(track.copy(alpha = 0.6f), Offset(0f, y), Size(size.width, h), r)
            drawRect(ink.copy(alpha = 0.10f), Offset(x(10.0), 0f), Size(x(20.0) - x(10.0), size.height))
            if (now > 0) drawRoundRect(BearColors.Data, Offset(0f, y), Size(maxOf(x(now), h), h), r)
            if (usual > 0) drawRect(ink.copy(alpha = 0.85f), Offset(x(usual) - 0.75.dp.toPx(), 1.dp.toPx()), Size(1.5.dp.toPx(), size.height - 2.dp.toPx()))
        }
        Text(Calc.fmt(Calc.round2(now)), Modifier.width(38.dp), style = MaterialTheme.typography.bodyMedium.numerals(), textAlign = TextAlign.End)
    }
}
