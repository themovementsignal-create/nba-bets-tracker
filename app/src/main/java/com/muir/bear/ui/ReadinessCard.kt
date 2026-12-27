package com.muir.bear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.muir.bear.data.CheckIn
import com.muir.bear.domain.Calc
import com.muir.bear.domain.HrvTrend
import com.muir.bear.domain.Insights
import com.muir.bear.domain.Night
import com.muir.bear.domain.Readiness
import com.muir.bear.domain.Readiness.Level
import com.muir.bear.domain.Readiness.Part
import kotlin.math.roundToInt

/** What the small cards behind the ring draw on. */
internal class ReadinessHistory(
    val nights: List<Night>, val sleepNeed: Double, val checkIns: List<CheckIn>, val loadDays: List<Insights.LoadDay>, val hrv: List<HrvTrend.Reading>, val today: Long,
)

/**
 * The one card that sums up today: a ring with a stretch for each thing Bear looks at, coloured by how it is. The
 * same six are named underneath; tap one for what's behind it. Never a made-up score.
 */
@Composable
internal fun ReadinessCard(result: Readiness.Result?, board: List<Readiness.Reading>, history: ReadinessHistory, checkedIn: Boolean, hrvToday: Boolean, nav: Nav) {
    val breath = rememberBreath()
    Column(
        Modifier.fillMaxWidth().bentoSurface(MaterialTheme.colorScheme.primary, glowAlpha = 0.08f + 0.10f * breath).padding(horizontal = 14.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val n = board.size
        val said = "Readiness: ${result?.call ?: "not known yet"}. " + board.joinToString { "${it.part.label} ${it.value ?: "not known"}" }
        Ring(
            board.mapIndexed { i, r -> RingArc((i + 0.04f) / n, (i + 0.96f) / n, r.level?.let { levelColor(it) } ?: MaterialTheme.colorScheme.surfaceVariant) },
            size = 204.dp, stroke = 6.dp, track = false,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { nav.go(if (checkedIn) Screen.Insights else Screen.CheckIn) }.testTag("readiness").semantics { contentDescription = said },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("READINESS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Gap(4)
                Text(result?.call ?: "Check in", style = if (result == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall)
                Gap(4)
                FinePrint(if (result == null) "to see how ready you are" else listOf(Level.GOOD to "good", Level.NEUTRAL to "fair", Level.POOR to "poor")
                    .mapNotNull { (l, word) -> board.count { it.level == l }.takeIf { it > 0 }?.let { "$it $word" } }.joinToString(", "))
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            board.chunked(3).forEach { row -> Row { row.forEach { PartCell(it, history, nav, Modifier.weight(1f)) } } }
        }
        if (!checkedIn || !hrvToday) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            if (!checkedIn) TextButton(onClick = { nav.go(Screen.CheckIn) }) { Text("Check in ›") }
            if (!hrvToday) TextButton(onClick = { nav.go(Screen.Hrv) }) { Text("Measure HRV ›") }
        }
    }
}

@Composable
private fun PartCell(r: Readiness.Reading, history: ReadinessHistory, nav: Nav, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "What's behind it") { open = true }.heightIn(min = 48.dp).padding(horizontal = 6.dp, vertical = 5.dp)) {
        Row {
            Canvas(Modifier.padding(top = 5.dp, end = 7.dp).size(6.dp)) { drawCircle(levelColor(r.level)) }
            Column {
                FinePrint(r.part.label)
                Text(r.value ?: "–", style = MaterialTheme.typography.titleSmall, maxLines = 1)
            }
        }
        InfoCard(open, { open = false }) {
            val s = remember(r, history) { story(r, history) }
            Text(s.title, style = MaterialTheme.typography.titleSmall)
            FinePrint(s.text)
            if (s.points.size >= 2) {
                Gap(8)
                Spark(s.points, history.today - s.weeks * 7, history.today, Modifier.fillMaxWidth().height(44.dp))
                Row(Modifier.fillMaxWidth()) {
                    Text("${s.weeks} weeks ago", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            TextButton(onClick = { open = false; nav.go(s.screen) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 18.dp)) { Text("${s.link} ›", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private class Story(val title: String, val text: String, val points: List<Pair<Long, Double>>, val weeks: Int, val link: String, val screen: Screen)

/** What's behind one part, in a sentence or two and its line over the last weeks. */
private fun story(r: Readiness.Reading, h: ReadinessHistory): Story {
    fun word(good: String, fair: String, poor: String, none: String) = when (r.level) { Level.GOOD -> good; Level.NEUTRAL -> fair; Level.POOR -> poor; null -> none }
    val month = h.today - 28
    val quarter = h.today - 84
    return when (r.part) {
        Part.SLEEP -> {
            val week = Insights.sleepStats(h.nights, h.sleepNeed, h.today)
            Story(
                word("Slept well", "A little under", "Short on sleep", "No sleep logged"),
                listOfNotNull(
                    r.reasons.takeIf { it.isNotEmpty() }?.joinToString(". ", postfix = "."),
                    week?.let { "You average %.1f h over the last week and need %s h.".format(it.avgHours, Calc.fmt(h.sleepNeed)) },
                ).joinToString(" ").ifEmpty { "Track tonight and it counts tomorrow." },
                h.nights.filter { it.day > month }.map { it.day to it.hours }.sortedBy { it.first }, 4, "Sleep", Screen.Sleep,
            )
        }
        Part.ENERGY -> Story(
            word("Plenty of energy", "Energy is so-so", "Low on energy", "Not checked in"), r.value?.let { "You said $it this morning." } ?: "It comes from your morning check-in.",
            h.checkIns.filter { it.day > month }.map { it.day to it.energy.toDouble() }.sortedBy { it.first }, 4, "Check-in", Screen.CheckIn,
        )
        Part.SORENESS -> Story(
            word("Hardly sore", "A bit sore", "Very sore", "Not checked in"), r.value?.let { "You said $it this morning, where 5 is very sore." } ?: "It comes from your morning check-in.",
            h.checkIns.filter { it.day > month }.map { it.day to it.soreness.toDouble() }.sortedBy { it.first }, 4, "Check-in", Screen.CheckIn,
        )
        Part.LOAD -> Story(
            Insights.formLabel(h.loadDays).substringBefore(':'),
            Insights.formRatio(h.loadDays)?.let { ratio ->
                // Form is fitness less fatigue, so a minus means fatigue is the higher of the two.
                val pct = (-ratio * 100).roundToInt()
                "Fatigue from the last week or so is " + (if (pct == 0) "level with" else "${kotlin.math.abs(pct)}% ${if (pct > 0) "above" else "below"}") + " your six-week average."
            } ?: "Bear needs about four weeks of training to know what's usual for you.",
            Insights.settled(h.loadDays).filter { it.day > quarter }.map { it.day to it.fatigue }, 12, "Training load", Screen.Insights,
        )
        Part.HRV -> {
            val s = HrvTrend.status(h.hrv, h.today)
            Story(
                when (s?.level) { HrvTrend.Level.LOW -> "Below your normal"; HrvTrend.Level.HIGH -> "Above your normal"; HrvTrend.Level.NORMAL -> "In your normal range"; null -> "Not enough mornings yet" },
                s?.let { "This week averages ${it.week.roundToInt()} ms. Your normal is ${it.low.roundToInt()} to ${it.high.roundToInt()}." }
                    ?: HrvTrend.morningsNeeded(h.hrv, h.today).let { "$it more ${if (it == 1) "morning" else "mornings"} and Bear can compare your week with your normal." },
                HrvTrend.weekly(h.hrv).filter { it.first > quarter }, 12, "Morning HRV", Screen.Hrv,
            )
        }
        Part.NIGGLES -> Story(
            word("All clear", "Something mild", "Worth looking after", "All clear"),
            r.reasons.joinToString(". ").ifEmpty { if (r.level == Level.NEUTRAL) "Logged this week, but under 5 of 10, so it doesn't hold you back." else "Nothing logged in the last week." }.let { if (it.endsWith(".")) it else "$it." },
            emptyList(), 4, "Niggles", Screen.Niggle,
        )
    }
}
