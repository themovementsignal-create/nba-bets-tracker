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

    LogScaffold("Insights", nav) {
        item { Muted("Built from what you log. Estimates for spotting trends, not lab measurements.") }

        // ---------- Fitness and fatigue ----------
        item {
            val days = Insights.fitnessFatigue(trainingLoads(summaries, activities), today)
            SectionCard("Fitness and fatigue") {
                val into = Insights.carriedInto(days, today)
                val last = days.lastOrNull()
                if (last == null) {
                    Muted("Finish a workout with a session RPE to start this.")
                } else {
                    Text(Insights.formLabel(into), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Gap(4)
                    val shown = days.filter { it.day > today - 56 }
                    LineChart(
                        listOf(
                            shown.map { it.day.toFloat() to it.fitness.toFloat() },
                            shown.map { it.day.toFloat() to it.fatigue.toFloat() },
                        ),
                        listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSurfaceVariant),
                        showPoints = false,
                    )
                    Gap(4)
                    StatLine("Fitness (6-week trend)", last.fitness.roundToInt().toString(), MaterialTheme.colorScheme.primary)
                    StatLine("Fatigue (last week or so)", last.fatigue.roundToInt().toString())
                    into.lastOrNull()?.let { StatLine("Form going into today", "%+d".format(it.form.roundToInt())) }
                    HowItWorks { Muted("Load = session RPE × minutes. Fitness is your average over about six weeks, fatigue over about one; form is the gap between them at the start of the day. Banister's model, as used by TrainingPeaks. It only sees load, so trust how you feel over it. A session you didn't rate gets your usual rating.") }
                }
            }
        }

        // ---------- Hard sets per muscle ----------
        item {
            SectionCard("Hard sets per muscle") {
                val d = data
                if (d == null) {
                    Muted("Loading…")
                } else {
                    val volumeSets = volumeSets(d.sets, d.exercises, d.workouts)
                    val weekStart = Calc.mondayOf(java.time.LocalDate.now()).toEpochDay()
                    val thisWeek = Insights.setsPerMuscle(volumeSets, weekStart, today)
                    val fourWeeks = Insights.setsPerMuscle(volumeSets, weekStart - 28, weekStart - 1).mapValues { it.value / 4 }
                    val muscles = Muscles.all.filter { (thisWeek[it] ?: 0.0) > 0 || (fourWeeks[it] ?: 0.0) > 0 }
                    if (muscles.isEmpty()) {
                        Muted("Log some workouts to see this.")
                    } else {
                        Row(Modifier.fillMaxWidth()) {
                            Text("", Modifier.width(96.dp))
                            Text("This week", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("4-wk avg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        muscles.forEach { m ->
                            val now = thisWeek[m] ?: 0.0
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(Muscles.label(m), Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium)
                                LinearProgressIndicator(
                                    progress = { (now / 20.0).toFloat().coerceIn(0f, 1f) },
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                Text(Calc.fmt(Calc.round2(now)), Modifier.width(32.dp), style = MaterialTheme.typography.bodyMedium)
                                Text(Calc.fmt(Math.round((fourWeeks[m] ?: 0.0) * 10) / 10.0), Modifier.width(36.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Gap(4)
                        Muted("About 10–20 hard sets a week per muscle builds it; fewer maintains.")
                        // Lifts Bear can't place, so nothing goes missing without saying so.
                        val untagged = d.sets.filter { it.completed && (d.workouts[it.workoutId]?.startedAt ?: 0) > System.currentTimeMillis() - 28 * 86_400_000L }
                            .mapNotNull { d.exercises[it.exerciseId] }.distinct().filter { it.muscles.isBlank() && !Muscles.isNotStrength(it.name) }
                        if (untagged.isNotEmpty()) {
                            Muted("Not counted, as Bear doesn't know what they work: ${untagged.joinToString(", ") { it.name }}. Edit the exercise to add its muscles.")
                        }
                        HowItWorks { Muted("Hard sets are working sets at RPE 7+ (or not rated). Main muscle counts 1, a muscle that also works counts ½. The bar is full at 20.") }
                    }
                }
            }
        }

        // ---------- Sleep ----------
        item {
            SectionCard("Sleep") {
                val nights = SleepNights.of(sleeps, ZoneId.systemDefault())
                val s7 = Insights.sleepStats(nights, sleepNeed, today)
                val s14 = Insights.sleepStats(nights, sleepNeed, today, 14)
                if (s7 == null) {
                    Muted("Track or log a few nights to see this.")
                } else {
                    StatLine("Average, last 7 days" + if (s7.nights < 7) " (${s7.nights} logged)" else "", "%.1f h".format(s7.avgHours))
                    StatLine("Sleep debt (need ${Calc.fmt(sleepNeed)} h)", "%.1f h".format(s7.debtHours),
                        if (s7.debtHours >= 5) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified)
                    s14?.bedSpreadMin?.let { StatLine("Bedtime varies by", "± ${it.roundToInt()} min") }
                    s14?.wakeSpreadMin?.let { StatLine("Wake time varies by", "± ${it.roundToInt()} min") }
                    Gap(4)
                    HowItWorks { Muted("Debt is how far the week's total falls short of your need; a long night pays back a short one. Regular bed and wake times (within about ±30 min) help recovery as much as total hours. Set your need in Targets & settings.") }
                }
            }
        }

        // ---------- Last 14 nights ----------
        item {
            SectionCard("Last 14 nights") {
                val zone = ZoneId.systemDefault()
                val days = (13 downTo 0).map { today - it }
                val nights = SleepNights.of(sleeps, zone).associateBy { it.day }
                val byDay = days.map { nights[it] }
                if (byDay.all { it == null }) {
                    Muted("Track or log a few nights to see this.")
                } else {
                    // Hours slept against your need (the dashed line).
                    LineChart(
                        listOf(days.indices.mapNotNull { i -> byDay[i]?.let { s -> i.toFloat() to s.hours.toFloat() } }),
                        listOf(MaterialTheme.colorScheme.primary),
                        targetY = sleepNeed.toFloat(),
                    )
                    Muted("Hours asleep each night; the line is your ${Calc.fmt(sleepNeed)} h need.")
                    Gap(8)
                    // Bedtimes as hours after 6 pm, so 23:00 and 00:30 sit close together.
                    val beds = days.indices.mapNotNull { i ->
                        byDay[i]?.let { s ->
                            val t = java.time.Instant.ofEpochMilli(s.bedAt).atZone(zone).toLocalTime()
                            i.toFloat() to (((t.hour * 60 + t.minute) - 18 * 60 + 1440) % 1440) / 60f
                        }
                    }
                    if (beds.size >= 3) {
                        LineChart(listOf(beds), listOf(MaterialTheme.colorScheme.tertiary))
                        val mean = beds.map { it.second }.average()
                        val h = ((mean + 18) % 24).toInt()
                        val m = ((mean % 1) * 60).roundToInt()
                        Muted("Bedtimes (higher = later); average about %02d:%02d. Steadier is better.".format(h, m.coerceAtMost(59)))
                    }
                }
            }
        }

        // ---------- HRV and resting heart rate ----------
        item {
            SectionCard("HRV and resting heart rate") {
                val recent = hrv.filter { it.at >= System.currentTimeMillis() - 60 * 86_400_000L }.sortedBy { it.at }
                if (recent.size < 2) {
                    Muted("Measure a few mornings in More → Morning HRV to see your trend.")
                } else {
                    val days = recent.map { (it.at / 86_400_000.0).toFloat() }
                    val all = recent.map { it.forTrend() }
                    // The week's average as a line through the scattered single readings.
                    val daily = HrvTrend.daily(all).toSortedMap()
                    val weekly = daily.keys.mapNotNull { d ->
                        val w = daily.filterKeys { it in (d - 6)..d }.values
                        if (w.size < HrvTrend.WEEK_MIN) null else d.toFloat() to kotlin.math.exp(w.average()).toFloat()
                    }
                    Text("HRV (RMSSD, ms)", style = MaterialTheme.typography.labelLarge)
                    LineChart(
                        listOf(days.indices.map { days[it] to recent[it].rmssdMs.toFloat() }, weekly),
                        listOf(MaterialTheme.colorScheme.outline, MaterialTheme.colorScheme.primary),
                        showPoints = false,
                    )
                    val status = HrvTrend.status(all, today)
                    Muted(
                        if (status != null) "This week ${status.week.roundToInt()} ms; your normal is ${status.low.roundToInt()}–${status.high.roundToInt()}. The bright line is the 7-day average, the faint one single mornings."
                        else HrvTrend.morningsNeeded(all, today).let { "$it more ${if (it == 1) "morning" else "mornings"} and Bear can show your normal range." },
                    )
                    Gap(8)
                    Text("Resting heart rate (bpm)", style = MaterialTheme.typography.labelLarge)
                    LineChart(listOf(days.indices.map { days[it] to recent[it].heartRate.toFloat() }), listOf(MaterialTheme.colorScheme.tertiary))
                    Muted("HRV drifting down and resting heart rate drifting up over several days usually means you need more recovery.")
                }
            }
        }

        // ---------- Strength trends ----------
        item {
            SectionCard("Strength trends") {
                val d = data
                if (d == null) {
                    Muted("Loading…")
                } else {
                    // Best estimated 1RM per session for each weight × reps lift (RPE-adjusted when rated).
                    val perExercise = d.sets
                        .filter { it.completed && !it.isWarmup && (it.weightKg ?: 0.0) > 0 && (it.reps ?: 0) > 0 }
                        .filter { d.exercises[it.exerciseId]?.type == ExerciseType.WEIGHT_REPS }
                        .filter { d.workouts[it.workoutId]?.endedAt != null }
                        .groupBy { it.exerciseId }
                        .mapValues { (_, sets) ->
                            // Only the 8 weeks compared, so older unrated sessions don't decide how these are judged.
                            Strength.perSession(
                                sets.groupBy { it.workoutId }.map { (wid, ws) ->
                                    d.workouts.getValue(wid).startedAt.toLocalDate().toEpochDay() to ws.map { it.asLift() }
                                }.filter { it.first > today - 56 },
                            )
                        }
                    val trends = perExercise.mapNotNull { (id, sessions) ->
                        Insights.strengthTrend(sessions, today)?.let { d.exercises.getValue(id) to it }
                    }.sortedByDescending { it.second.sessions }.take(8)
                    if (trends.isEmpty()) {
                        Muted("Lifts done in the last 4 weeks will show here.")
                    } else {
                        trends.forEach { (e, t) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                Text("${(t.recentBest * 2).roundToInt() / 2.0} kg", style = MaterialTheme.typography.bodyMedium)
                            }
                            val note = when {
                                t.plateau -> "Flat for 4 weeks. Worth a look at your next review: rep range, load or a lighter week."
                                t.changePct != null -> "%+.1f%% vs the 4 weeks before".format(t.changePct)
                                else -> "New in the last 4 weeks"
                            }
                            Text(
                                note, style = MaterialTheme.typography.bodySmall,
                                color = if (t.plateau) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Gap(4)
                        Muted("Best estimated 1RM in the last 4 weeks, counting the reps you had left (from your RPE). Good to about ±5%, so small changes are noise.")
                    }
                }
            }
        }
    }
}
