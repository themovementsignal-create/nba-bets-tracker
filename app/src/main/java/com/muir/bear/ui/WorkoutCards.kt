package com.muir.bear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.domain.Calc
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.NextLoad
import com.muir.bear.domain.WorkoutFlow
import com.muir.bear.domain.describeSet
import com.muir.bear.domain.scoreText
import kotlinx.coroutines.delay

/** What the cards can ask for. The screen does it. */
internal class WorkoutActs(
    val addSet: (List<Entry>) -> Unit,
    val swap: (Entry) -> Unit,
    val remove: (Entry) -> Unit,
    val takeOut: (Entry) -> Unit,
    val split: (WorkoutFlow.Block) -> Unit,
    val later: (WorkoutFlow.Block) -> Unit,
    val plates: (Entry) -> Unit,
    val history: (Entry) -> Unit,
    val pickRest: (Exercise) -> Unit,
)

/** How long a finished set stays where it is before the page moves on, so you see it land. */
internal const val SETTLE_MS = 650L

/**
 * The exercises being done now: one, or a round of several. Also a finished one opened again.
 * [runningId]: the set whose own countdown is on. [canWait]: there is something else to go to first.
 */
@Composable
internal fun BlockCard(
    block: WorkoutFlow.Block, entries: List<Entry>, active: Boolean, runningId: Long?, canWait: Boolean,
    acts: WorkoutActs, dragHandle: Modifier = Modifier, onClose: (() -> Unit)? = null,
) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = MaterialTheme.shapes.medium
    // In a round everyone rests together, for as long as the last exercise asks.
    val rest = entries.last().exercise.restSeconds
    val next = if (active) WorkoutFlow.next(block) else null
    val round = block.isRound
    var why by remember { mutableStateOf(false) }
    var trend by remember { mutableStateOf(false) }

    @Composable
    fun Sets(e: Entry, i: Int) {
        val mayRest = WorkoutFlow.restsAfter(block, e.id, i)
        SetRow(
            e, i, isNext = next?.groupId == e.id && next.round == i, inRound = round, rest = if (mayRest) rest else 0,
            // Timed sets run on into the next one by themselves, unless someone else's turn comes first.
            runsOn = block.groups.none { it.id != e.id && it.done.any { d -> !d } },
            running = e.sets[i].id == runningId, onHistory = { acts.history(e) },
        )
    }

    Column(
        Modifier.fillMaxWidth()
            .bentoSurface(if (active) primary else glowFor(entries.first().name), glowAlpha = if (active) 0.20f else 0.10f)
            .then(if (active) Modifier.border(1.dp, primary.copy(alpha = 0.4f), shape) else Modifier)
            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
    ) {
        // Long-press the header to pick the card up and drag it.
        Row(dragHandle.testTag("exerciseHeader"), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(26.dp).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
                if (active) DragMark(MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f)) {
                if (round) {
                    Text("Round ${(next?.round ?: (block.rounds - 1)) + 1} of ${block.rounds}", style = MaterialTheme.typography.titleLarge)
                    FinePrint("${entries.size} exercises" + if (rest > 0) " · rest ${fmtClock(rest.toLong())} after each round" else "")
                } else {
                    val e = entries.single()
                    Box {
                        Text(e.name, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "How it's going") { trend = true }, style = MaterialTheme.typography.titleLarge)
                        TrendCard(e, trend, { trend = false }, { acts.history(e) })
                    }
                    Box {
                        FineStack(e, rest) { if (e.advice != null || e.oneRm != null) why = true else trend = true }
                        WhyCard(e, why) { why = false }
                    }
                }
            }
            BlockMenu(block, entries, rest, canWait, acts)
        }
        Gap(4)
        if (round) Rounds(entries, block, next?.round, active) { e, i -> Sets(e, i) } else {
            val e = entries.single()
            Headings(e.type, inRound = false)
            e.sets.forEachIndexed { i, s -> key(s.id) { Sets(e, i); Gap(6) } }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            TextButton(onClick = { acts.addSet(entries) }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (round) "+ Add round" else "+ Add set") }
            if (round && onClose == null) TextButton(onClick = { acts.split(block) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Split up") }
            onClose?.let { TextButton(onClick = it, modifier = Modifier.heightIn(min = 48.dp)) { Text("Close") } }
        }
    }
}

/** The round you're on in full; the others are one line each, and open with a tap. */
@Composable
private fun Rounds(entries: List<Entry>, block: WorkoutFlow.Block, now: Int?, active: Boolean, row: @Composable (Entry, Int) -> Unit) {
    // A finished round stays put for a moment before it folds, so you see the last tick land.
    var shown by remember(block.id) { mutableIntStateOf(now ?: (block.rounds - 1)) }
    LaunchedEffect(now) {
        val to = now ?: return@LaunchedEffect
        if (shown < to) delay(SETTLE_MS)
        shown = to
    }
    val opened = remember(block.id) { mutableStateListOf<Int>() }
    for (r in 0 until block.rounds) key(r) {
        val here = entries.filter { r < it.sets.size }
        val open = !active || r == shown || r in opened
        if (open) {
            if (r != shown || !active) FinePrint("Round ${r + 1}", Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp))
            here.forEachIndexed { n, e ->
                // One set of headings, and again only where the boxes mean something else.
                if (n == 0 || fieldLabels(e.type) != fieldLabels(here[n - 1].type)) Headings(e.type, inRound = true)
                key(e.sets[r].id) { row(e, r); Gap(6) }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).clickable { opened += r }.padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                FinePrint("Round ${r + 1}")
                val done = here.all { it.sets[r].completed }
                FinePrint(
                    if (done) here.joinToString { describeSet(it.type, it.sets[r]) } else if (here.any { it.sets[r].completed }) "Started" else "To do",
                    Modifier.weight(1f), align = TextAlign.End,
                )
            }
        }
    }
}

/** SET · PREVIOUS · KG · REPS, lined up with the boxes below. */
@Composable
private fun Headings(type: String, inRound: Boolean) {
    val (first, second) = fieldLabels(type)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (inRound) Spacer(Modifier.weight(1f)) else {
            HeaderCell("SET", SetCol)
            Text("PREVIOUS", Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HeaderCell(first, KgCol)
        Spacer(Modifier.width(ColGap))
        HeaderCell(second, SecondCol)
        Spacer(Modifier.width(ColGap + CheckCol))
    }
}

/** The small stack under a lift's name. Each line is quiet; one that has just changed glows for a moment. */
@Composable
private fun FineStack(e: Entry, rest: Int, onTap: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Why these numbers") { onTap() }) {
        val sets = if (e.working.isEmpty()) "Warm-up · ${count(e.sets.size, "set")}" else count(e.working.size, "set")
        FinePrint(sets + if (rest > 0) " · rest ${fmtClock(rest.toLong())}" else "")
        if (e.target.isNotEmpty()) FinePrint("Target ${e.target}", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
        e.advice?.let { a ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Changing("Suggested: ${Calc.fmt(a.kg)} kg × ${a.reps} @ 8")
                if (a.direction != 0) { HGap(5); AdviceArrow(a) }
            }
        }
        e.oneRm?.let { m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Changing("Est. 1RM ${m.standing}" + (m.now?.let { " → $it" } ?: "") + " kg")
                if (m.now != null) { HGap(5); SmallArrow(label = "Up today") }
            }
        }
    }
}

@Composable
private fun Changing(text: String) {
    val glow = remember { Animatable(0f) }
    var last by remember { mutableStateOf(text) }
    LaunchedEffect(text) { if (text != last) { last = text; glow.snapTo(1f); glow.animateTo(0f, tween(450, 450)) } }
    FinePrint(text, color = lerp(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.primary, glow.value))
}

@Composable
internal fun AdviceArrow(a: NextLoad.Advice) = SmallArrow(up = a.direction > 0, label = if (a.direction > 0) "More than planned" else "Less than planned")

@Composable
private fun BlockMenu(block: WorkoutFlow.Block, entries: List<Entry>, rest: Int, canWait: Boolean, acts: WorkoutActs) {
    var open by remember { mutableStateOf(false) }
    // In a round: which exercise's own options are showing.
    var one by remember { mutableStateOf<Long?>(null) }
    fun shut() { open = false; one = null }

    @Composable
    fun Item(text: String, act: () -> Unit) = DropdownMenuItem(text = { Text(text) }, onClick = { shut(); act() })

    @Composable
    fun Own(e: Entry) {
        Item("Swap exercise") { acts.swap(e) }
        if (e.type == ExerciseType.WEIGHT_REPS || e.exercise.barId != null) Item("Plate calculator") { acts.plates(e) }
        Item("History & PRs") { acts.history(e) }
    }
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { contentDescription = "Options for ${if (block.isRound) "this round" else entries.single().name}" }) {
            Text("⋮", style = MaterialTheme.typography.titleLarge)
        }
        DropdownMenu(expanded = open, onDismissRequest = { shut() }) {
            val picked = entries.firstOrNull { it.id == one }
            val restText = if (rest > 0) fmtClock(rest.toLong()) else "off"
            when {
                !block.isRound -> {
                    val e = entries.single()
                    Own(e)
                    Item("Rest timer: $restText") { acts.pickRest(e.exercise) }
                    if (canWait) Item("Do later") { acts.later(block) }
                    Item("Remove exercise") { acts.remove(e) }
                }
                picked != null -> {
                    Own(picked)
                    Item("Take out of the round") { acts.takeOut(picked) }
                    Item("Remove exercise") { acts.remove(picked) }
                }
                else -> {
                    entries.forEach { e -> DropdownMenuItem(text = { Text("${e.name} ›") }, onClick = { one = e.id }) }
                    Item("Rest after a round: $restText") { acts.pickRest(entries.last().exercise) }
                    if (canWait) Item("Do later") { acts.later(block) }
                    Item("Split up") { acts.split(block) }
                }
            }
        }
    }
}

/** Something still to do, on one line. Tap it to start it now or to do it together with what you're on. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WaitingRow(block: WorkoutFlow.Block, entries: List<Entry>, open: Boolean, together: String?, dragHandle: Modifier, onTap: () -> Unit, onNow: () -> Unit, onTogether: () -> Unit) {
    val started = block.started
    val line = when {
        started -> "${count(block.setsLeft, "set")} left"
        block.isRound -> "${count(block.rounds, "round")} together"
        else -> entries.single().waitingLine
    }
    Column(Modifier.fillMaxWidth().bentoSurface(glowFor(entries.first().name), glowAlpha = 0.05f)) {
        Row(
            dragHandle.fillMaxWidth().testTag("waiting").clickable { onTap() }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                QuietTitle(entries.joinToString(" + ") { it.name })
                FinePrint(line)
            }
            if (started) FinePrint("Started", color = MaterialTheme.colorScheme.primary)
            else entries.singleOrNull()?.let { e -> e.past.previous.firstOrNull()?.let { FinePrint("Last ${describeSet(e.type, it)}") } }
        }
        if (open) FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = onNow, modifier = Modifier.heightIn(min = 48.dp)) { Text("Do this now") }
            together?.let { OutlinedButton(onClick = onTogether, modifier = Modifier.heightIn(min = 48.dp)) { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } }
        }
    }
}

/** Something finished, on one line. Tap it to look again, change a number or add a set. */
@Composable
internal fun DoneRow(block: WorkoutFlow.Block, entries: List<Entry>, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().bentoSurface(glowFor(entries.first().name), onTap, glowAlpha = 0.05f).testTag("done").heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            QuietTitle(entries.joinToString(" + ") { it.name })
            FinePrint(entries.singleOrNull()?.doneLine ?: count(block.rounds, "round"))
        }
        if (entries.any { it.record != null }) Trophy() else if (entries.any { it.moved }) SmallArrow(label = "More than last time")
    }
}

@Composable
private fun QuietTitle(text: String) =
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f), maxLines = 2, overflow = TextOverflow.Ellipsis)

// ---------- The small cards behind the numbers ----------

/** Where the suggestion comes from. */
@Composable
private fun WhyCard(e: Entry, open: Boolean, onDismiss: () -> Unit) = InfoCard(open, onDismiss) {
    val a = e.advice
    if (a == null) {
        Text("Estimated 1RM", style = MaterialTheme.typography.titleSmall)
        FinePrint("The most you could probably lift once, worked out from the weight, the reps and how many you had left.")
        Fact("Typical error", "about 5%")
    } else {
        val kg = "${Calc.fmt(a.kg)} kg"
        Text(if (a.direction > 0) "Room to push" else if (a.direction < 0) "Ease off a little" else "Right on track", style = MaterialTheme.typography.titleSmall)
        FinePrint(
            when {
                a.fromToday && a.direction > 0 -> "Your last rated set left some in the tank. Go up to $kg."
                a.fromToday && a.direction < 0 -> "Your last rated set was close to your limit. Ease off to $kg."
                a.fromToday -> "Your last rated set was right where it should be. $kg is about right."
                a.direction > 0 -> "Your last rated session says there's more in you. $kg should leave about 2 reps."
                a.direction < 0 -> "$kg should leave about 2 reps. ${e.nextKg?.let { Calc.fmt(it) }} kg is a push today."
                else -> "$kg should leave you about 2 reps."
            },
        )
        Gap(6)
        Fact("Aims for", "${count(a.reps, "rep")}, 2 left")
        Fact("Based on", if (a.fromToday) "today's sets" else "your last rated session")
        // On 300 rated sets of real training: 9 in 10 within 5% from a set rated today, half of them from an earlier session.
        if (a.fromToday) Fact("Usually within", "5%") else Fact("Typical error", "about 5%")
    }
}

/** How this exercise is going: the last 12 weeks in one small line, and the way to the full story. */
@Composable
internal fun TrendCard(e: Entry, open: Boolean, onDismiss: () -> Unit, onHistory: () -> Unit, onSetOptions: (() -> Unit)? = null) {
    val bodyKg = LocalBodyKg.current
    InfoCard(open, onDismiss) {
        val today = remember { today() }
        val v = remember(e.past, e.type, bodyKg) { LiftTrend.of(e.type, e.past.history, today, bodyKg) { it.toLocalDate().toEpochDay() } }
        Text(
            when (v.verdict) {
                LiftTrend.Verdict.UP -> "Tracking well"
                LiftTrend.Verdict.STEADY -> "Holding steady"
                LiftTrend.Verdict.DOWN -> "Below last month"
                LiftTrend.Verdict.NEW -> if (e.past.history.isEmpty()) "First time" else "Early days"
            },
            style = MaterialTheme.typography.titleSmall,
        )
        val recent = v.recent
        val before = v.before
        val best = when (e.type) {
            ExerciseType.WEIGHT_REPS -> "Estimated 1RM"
            ExerciseType.TIMED -> "Longest"
            else -> "Best"
        }
        FinePrint(
            when {
                recent != null && before != null -> "$best ${scoreText(e.type, recent)} in the last 4 weeks, ${scoreText(e.type, before)} in the 4 before."
                e.past.history.isEmpty() -> "Do it today and Bear starts keeping track."
                else -> "There isn't enough in the last 8 weeks to compare yet."
            },
        )
        if (v.points.size > 1) Spark(v.points, today - LiftTrend.WEEKS * 7, today)
        Gap(6)
        e.past.previous.firstOrNull()?.let { Fact("Last time", describeSet(e.type, it)) }
        if (e.target.isNotEmpty()) Fact("Target today", e.target)
        e.advice?.let { Fact("Suggested", "${Calc.fmt(it.kg)} kg × ${it.reps} @ 8") }
        e.oneRm?.let { Fact("Est. 1RM", "${it.now ?: it.standing} kg") }
        Row {
            if (e.past.history.isNotEmpty()) CardLink("Full history ›") { onDismiss(); onHistory() }
            onSetOptions?.let { CardLink("This set ›", it) }
        }
    }
}

@Composable
private fun CardLink(text: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, contentPadding = androidx.compose.foundation.layout.PaddingValues(end = 18.dp), modifier = Modifier.heightIn(min = 48.dp)) { Text(text, style = MaterialTheme.typography.bodySmall) }

@Composable
private fun Fact(label: String, value: String) = Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    FinePrint(label, Modifier.weight(1f))
    FinePrint(value, color = MaterialTheme.colorScheme.onSurface, align = TextAlign.End)
}

/** A thin line over time with a dot at the latest point. [from] and [to] are days, so gaps in training show as gaps. */
@Composable
private fun Spark(points: List<Pair<Long, Double>>, from: Long, to: Long) {
    val line = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.onSurface
    Gap(8)
    Canvas(Modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "The last 12 weeks" }) {
        val lo = points.minOf { it.second }
        val span = (points.maxOf { it.second } - lo).takeIf { it > 0 } ?: 1.0
        val r = 2.5.dp.toPx()
        fun at(p: Pair<Long, Double>) = Offset(
            r + (size.width - 2 * r) * ((p.first - from).toFloat() / (to - from)).coerceIn(0f, 1f),
            if (points.all { it.second == lo }) size.height / 2 else r + (size.height - 2 * r) * (1 - ((p.second - lo) / span).toFloat()),
        )
        val path = Path().apply { points.forEachIndexed { i, p -> at(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
        drawPath(path, line, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(dot, r, at(points.last()))
    }
    Row(Modifier.fillMaxWidth()) {
        val style = MaterialTheme.typography.labelSmall
        val c = MaterialTheme.colorScheme.onSurfaceVariant
        Text("12 weeks ago", Modifier.weight(1f), style = style, color = c)
        Text("Now", style = style, color = c)
    }
}
