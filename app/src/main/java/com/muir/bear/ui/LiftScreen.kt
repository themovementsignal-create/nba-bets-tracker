package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.Insights
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.describeSet
import com.muir.bear.domain.scoreLabel
import com.muir.bear.domain.scoreText
import com.muir.bear.domain.setScore
import com.muir.bear.ui.theme.BearColors
import kotlin.math.roundToInt

/** The stretches the chart can show, in days. */
private val Ranges = listOf("4 wk" to 28L, "12 wk" to 84L, "1 yr" to 365L, "All" to null)

/** One exercise: am I getting better? The answer first, then the line, the numbers behind it, records and every session. */
@Composable
fun ExerciseDetailScreen(exerciseId: Long, nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val exercise by dao.exerciseFlow(exerciseId).collectAsState(initial = null)
    val history by dao.historyFlow(exerciseId).collectAsState(initial = null)
    var picked by rememberSaveable(exerciseId) { mutableStateOf<Int?>(null) }
    val ex = exercise
    Scaffold(topBar = {
        AppTopBar(ex?.name ?: "Exercise", onBack = { nav.back() }) {
            TextButton(onClick = { nav.go(Screen.ExerciseEdit(exerciseId)) }) { Text("Edit") }
        }
    }) { padding ->
        val sets = history
        if (ex == null || sets == null) return@Scaffold
        val today = today()
        fun day(at: Long) = at.toLocalDate().toEpochDay()
        val type = ex.type
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (sets.none { !it.set.isWarmup }) {
                item { Muted("No completed sets yet. Its line, records and every session show here once you've done it.") }
                return@LazyColumn
            }
            item {
                val now = remember(sets, bodyKg) { LiftTrend.of(type, sets, today, bodyKg, ::day) }
                // Opens on 12 weeks, or on everything when it hasn't been done for longer than that.
                val range = picked ?: if (now.points.size >= 2) 1 else 3
                val days = Ranges[range].second
                val since = days?.let { today - it } ?: Long.MIN_VALUE
                val line = remember(sets, bodyKg, range) { LiftTrend.line(type, sets, since, bodyKg, ::day, keepAll = range > 1) }
                val latest = remember(sets, bodyKg) { LiftTrend.line(type, sets, Long.MIN_VALUE, bodyKg, ::day, keepAll = true).points.lastOrNull() }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    FinePrint(scoreLabel(type).substringBefore(" ("))
                    Row(verticalAlignment = Alignment.Bottom) {
                        (now.recent ?: latest?.second)?.let { BigNumber(scoreText(type, it), MaterialTheme.typography.displayMedium, Modifier.weight(1f)) }
                        Change(type, now)
                    }
                    FinePrint(if (now.recent != null) "Your best in the last 4 weeks" else latest?.let { "Last done ${fmtDay(it.first)}" } ?: "")
                    Gap(4)
                    Segments(Ranges.map { it.first }, range) { picked = it }
                    TrendChart(
                        listOf(ChartLine(line.points.map { it.first.toFloat() to it.second.toFloat() }, BearColors.Data, marks = remember(line) { LiftTrend.highs(line.points) })),
                        value = { scoreText(type, it.toDouble()) },
                        range = days?.let { (today - it).toFloat()..today.toFloat() },
                        height = 176.dp, replay = range,
                        empty = "Not done in this time.",
                    )
                    if (line.points.size > 2) FinePrint("A ring marks a new high." + if (line.repsOnly) " Some of these sessions weren't rated, so all are judged on the reps you did." else if (type == ExerciseType.WEIGHT_REPS) " Good to about 5%, so small dips are noise." else "")
                }
            }
            item {
                val range = picked ?: 1
                val since = Ranges[range].second?.let { today - it } ?: Long.MIN_VALUE
                val shown = remember(sets, range) { sets.filter { day(it.startedAt) > since } }
                if (shown.isNotEmpty()) Figures(inShort(type, shown, bodyKg, today, ::day))
            }
            item {
                Column {
                    Text("Records", style = MaterialTheme.typography.titleMedium)
                    personalRecords(type, sets, bodyKg).forEach { pr ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Trophy(18.dp)
                            Column(Modifier.weight(1f)) {
                                Text(pr.value, style = MaterialTheme.typography.titleSmall)
                                FinePrint(pr.label)
                            }
                            FinePrint(fmtDate(pr.date))
                        }
                    }
                }
            }
            item { Text("Every session", style = MaterialTheme.typography.titleMedium) }
            items(sets.groupBy { it.set.workoutId }.entries.toList(), key = { it.key }) { (wid, ss) ->
                SectionCard(onClick = { nav.go(Screen.WorkoutDetail(wid)) }) {
                    Text("${fmtDate(ss.first().startedAt)} · ${ss.first().workoutName}", style = MaterialTheme.typography.titleSmall)
                    Muted(ss.joinToString("   ") { (if (it.set.isWarmup) "W " else "") + describeSet(type, it.set) })
                }
            }
        }
    }
}

/** This month against the one before, the same comparison as everywhere else. */
@Composable
private fun Change(type: String, v: LiftTrend.View) {
    val now = v.recent
    val before = v.before
    if (now == null || before == null) return
    val by = kotlin.math.abs(now - before)
    Row(Modifier.padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (v.verdict == LiftTrend.Verdict.UP) SmallArrow()
        if (v.verdict == LiftTrend.Verdict.DOWN) SmallArrow(up = false, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FinePrint(
            if (v.verdict == LiftTrend.Verdict.STEADY || by.roundToInt() == 0) "Steady on the 4 weeks before" else "${scoreText(type, by)} on the 4 weeks before",
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private fun inShort(type: String, sets: List<SetWithTime>, bodyKg: Double, today: Long, day: (Long) -> Long): List<Figure> {
    val working = sets.filter { !it.set.isWarmup }
    val weeks = ((today - sets.minOf { day(it.startedAt) } + 1) / 7.0).coerceAtLeast(1.0)
    val hard = working.count { Insights.isHard(Insights.SetForVolume(0, emptyList(), emptyList(), it.set.rpe, false)) } / weeks
    return listOfNotNull(
        working.maxByOrNull { setScore(type, it.set, bodyKg) }?.let { Figure("Best set", describeSet(type, it.set)) },
        Figure("Sessions", "${sets.distinctBy { it.set.workoutId }.size}"),
        Figure("Hard sets", "${if (hard < 10) "%.1f".format(hard).removeSuffix(".0") else "${hard.roundToInt()}"} a week"),
    )
}
