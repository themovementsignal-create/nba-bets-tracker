@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.muir.bear.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.Pref
import com.muir.bear.data.Prefs
import com.muir.bear.data.put
import com.muir.bear.domain.BlockReport
import com.muir.bear.domain.Calc
import com.muir.bear.domain.LiftTrend
import com.muir.bear.domain.MainLifts
import com.muir.bear.domain.Muscles
import com.muir.bear.domain.WeekPlan
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private fun shortDay(day: Long) = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
private fun <T> save(p: Pref<T>, value: T) { Graph.scope.launch { Graph.dao.put(p, value) } }
private fun add(id: Long, sets: Int) { Graph.scope.launch { Actions.addToNext(id, sets) } }
private fun sets(n: Int, more: Boolean = false) = "$n " + (if (more) "more " else "") + if (n == 1) "set" else "sets"

/** What's worth adding to the workout you're in: what the pushed muscles are short of, and main lifts that were missed. */
fun Block.worthAdding(): List<Exercise> =
    (muscles.mapNotNull { m -> m.add?.let { exercises[it.exerciseId] } } + if (picked) lifts.filter { it.turn.missed != null && !it.inNext }.map { it.exercise } else emptyList()).distinctBy { it.id }

/** This block: the few lifts it's judged on, the muscles it pushes, and when to look back. */
@Composable
fun BlockScreen(nav: Nav) {
    val block = rememberBlock()
    var choosing by rememberSaveable { mutableStateOf(false) }
    var restarting by rememberSaveable { mutableStateOf(false) }
    LogScaffold("This block", nav) {
        val b = block ?: return@LogScaffold
        item {
            Figures(
                listOf(
                    Figure("Started", b.status?.let { shortDay(it.startDay) } ?: "–"),
                    Figure("Week", b.status?.let { "${it.weeksDone + 1} of ${maxOf(it.reviewWeeks, it.weeksDone + 1)}" } ?: "–"),
                    Figure("Sessions", "${b.sessions}"),
                ),
                Modifier.padding(vertical = 6.dp),
            )
        }
        item {
            SectionCard("Main lifts") {
                if (b.picked) {
                    b.lifts.forEach { l -> InBlockRow(l, b, nav) }
                    Gap(4)
                    FinePrint((if (b.start == b.status?.startDay) "Since the block started" else "Over the last 12 weeks") + ". An arrow means more than its usual ups and downs.")
                    MainLifts.tooFarApart(b.lifts.map { it.inBlock.size }, today() - b.start + 1)?.let {
                        Gap(6)
                        FinePrint("Each comes up about every $it days. Twice a week builds strength faster.")
                    }
                } else if (b.suggested.isEmpty()) FinePrint("You only see progress on lifts you repeat. Pick 6 to 8 and keep them for the whole block.")
                else {
                    FinePrint("You only see progress on lifts you repeat. Pick 6 to 8 and keep them for the whole block. From your sessions:")
                    Gap(8)
                    b.suggested.forEach { Text(it.name, Modifier.padding(vertical = 3.dp), style = MaterialTheme.typography.titleSmall) }
                    Gap(10)
                    BigButton("Use these ${b.suggested.size}", onClick = { save(Prefs.MAIN_LIFTS, b.suggested.map { it.id }) })
                }
                CardLink(if (b.picked) "Change" else "Choose them myself") { choosing = true }
            }
        }
        item { LeftThisWeek(b, nav, pick = true) }
        item {
            SectionCard("Looking back") {
                FinePrint("What each lift did over the block, ready to share with Claude to plan the next one.")
                Gap(10)
                BigButton("Training report", onClick = { nav.go(Screen.Report) }, secondary = true)
                CardLink("Start a new block") { restarting = true }
            }
        }
    }
    if (choosing && block != null) MainLiftsDialog(block, onDismiss = { choosing = false })
    if (restarting) AlertDialog(
        onDismissRequest = { restarting = false },
        title = { DialogTitle("Start a new block today?") },
        text = { Text("Main lifts are compared from today on. Your workouts and history stay as they are.") },
        confirmButton = { TextButton(onClick = { restarting = false; Graph.scope.launch { Actions.startNewBlock() } }) { Text("Start") } },
        dismissButton = { TextButton(onClick = { restarting = false }) { Text("Cancel") } },
    )
}

/** What to say about a lift that was missed; null when it wasn't. */
private fun missedNote(l: BlockLift): String? = l.turn.missed?.let { m ->
    (if (m.session != null) "Missed ${shortDay(m.day)}" else "${l.turn.since} sessions without it") + if (l.inNext) " · up next" else ""
}

/** A lift over this block: how often, its line, and how far it moved. */
@Composable
private fun InBlockRow(l: BlockLift, b: Block, nav: Nav) {
    val missed = missedNote(l)
    val n = l.inBlock.size
    LiftRow(
        l.exercise.name,
        missed ?: when {
            n == 0 -> "Not done yet"
            n < 4 -> (if (n == 1) "1 session" else "$n sessions") + ", too few to say"
            else -> "$n sessions, " + BlockReport.moved(l.move?.verdict ?: LiftTrend.Verdict.NEW)
        },
        l.move?.let { BlockReport.signed(it.pct.roundToInt()) } ?: "–", l.inBlock, b.start, today(), up = l.move?.verdict == LiftTrend.Verdict.UP,
        stands = missed != null, onAdd = if (missed != null && !l.inNext) ({ add(l.exercise.id, l.sets) }) else null,
    ) { nav.go(Screen.ExerciseDetail(l.exercise.id)) }
}

/** Today's card: each main lift on a line, with words only when one was missed. */
@Composable
fun MainLiftsCard(b: Block?, nav: Nav) {
    SectionCard("Main lifts", onClick = { nav.go(Screen.Block) }) {
        if (b == null) return@SectionCard
        val today = today()
        val shown = b.lifts.filter { b.picked || it.value != null }
        if (shown.isEmpty()) FinePrint("Your main lifts show here once you've trained them.")
        shown.forEach { l ->
            val missed = if (b.picked) missedNote(l) else null
            LiftRow(
                l.exercise.name, missed ?: if (l.value == null) "Not done yet" else null, l.value ?: "–", l.trend.points, today - LiftTrend.WEEKS * 7, today,
                // The same call as on the block's page.
                up = (if (b.picked) l.move?.verdict else l.trend.verdict) == LiftTrend.Verdict.UP, stands = missed != null,
                onAdd = if (missed != null && !l.inNext) ({ add(l.exercise.id, l.sets) }) else null,
            ) { nav.go(Screen.ExerciseDetail(l.exercise.id)) }
        }
        if (shown.isNotEmpty()) FinePrint(if (b.picked) "Best in the last 4 weeks, line over 12. An arrow: moved up this block." else "The two you do most.")
        if (!b.picked) CardLink("Choose your main lifts ›") { nav.go(Screen.Block) }
    }
}

/** The pushed muscles: done, planned, and what to add. [pick]: with the choice of muscles and the target (the block's page). */
@Composable
fun LeftThisWeek(b: Block?, nav: Nav, pick: Boolean = false) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    SectionCard("Left this week", onClick = if (pick) null else ({ nav.go(Screen.Block) })) {
        if (b == null) return@SectionCard
        if (b.muscles.isEmpty()) {
            FinePrint("Pick two or three muscles to push, and Bear says what to add to your next session.")
            if (!pick) CardLink("Choose muscles ›") { nav.go(Screen.Block) }
        }
        b.muscles.forEach { PushRow(it, b) }
        // Without a "Next session" card to show them on.
        if (b.next == null) ExtrasRow(b)
        val more = b.muscles.sumOf { it.add?.sets ?: 0 }
        if (more > 0) b.minutesPerSet?.let { FinePrint("All of it would add about ${(more * it).roundToInt()} min, at your usual pace.") }
        if (pick) {
            if (b.muscles.isNotEmpty()) FinePrint("Solid is done, faint is in the sessions you have left this week.")
            // Stays open for the second and third.
            if (choosing || b.muscles.isEmpty()) MusclePicker(b) { choosing = true }
            if (b.muscles.isNotEmpty()) CardLink(if (choosing) "Done" else "Change") { choosing = !choosing }
        }
    }
}

@Composable
private fun PushRow(m: WeekPlan.Muscle, b: Block) {
    val name = Muscles.label(m.muscle)
    val planned = m.next + m.later
    val said = "$name: ${Calc.fmt(m.done)} of ${m.target} hard sets this week" + if (planned > 0) ", ${Calc.fmt(planned)} planned" else ""
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { contentDescription = said }) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                BigNumber(Calc.fmt(m.done), MaterialTheme.typography.titleLarge)
                FinePrint(" of ${m.target}", Modifier.padding(bottom = 2.dp))
            }
            Gap(2)
            GoalBar((m.done / m.target).toFloat(), planned = (planned / m.target).toFloat())
        }
        val a = m.add
        Row(Modifier.heightIn(min = if (a != null) 48.dp else 22.dp), verticalAlignment = Alignment.CenterVertically) {
            FinePrint(
                when {
                    m.reached -> "Done for this week"
                    b.sessionsLeft == 0 -> "Starts again on Monday"
                    m.left == 0 -> if (m.target - m.done - m.next >= 1) "Your coming sessions cover it" else if (b.inSession) "This session covers it" else "Your next session covers it"
                    a != null -> "${sets(a.sets, more = true)} of ${b.exercises[a.exerciseId]?.name}"
                    else -> "${sets(m.left)} short, and nothing you do lately fits in"
                },
                Modifier.weight(1f),
            )
            if (a != null) AddPill("Add ${a.sets}", Modifier.testTag("add")) { add(a.exerciseId, a.sets) }
        }
    }
}

/** Sets waiting for the next session; tap one to drop it. */
@Composable
fun ExtrasRow(b: Block) {
    if (b.extras.isEmpty()) return
    FinePrint("Added by you")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        b.extras.forEach { (e, n) -> AddPill("${e.name} × $n  ✕") { Graph.scope.launch { Actions.dropFromNext(e.id) } } }
    }
}

@Composable
private fun MusclePicker(b: Block, onPick: () -> Unit) {
    val picked = Prefs.PUSH_MUSCLES.state()
    val target = Prefs.PUSH_SETS.state()
    Gap(8)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Muscles.all.forEach { m ->
            val on = m in picked
            FilterChip(
                selected = on, enabled = on || picked.size < WeekPlan.MOST_MUSCLES, modifier = Modifier.testTag("push-$m"),
                onClick = { onPick(); save(Prefs.PUSH_MUSCLES, if (on) picked - m else picked + m) },
                label = { Text("${Muscles.label(m)} ${(b.usualSets[m] ?: 0.0).roundToInt()}") },
            )
        }
    }
    FinePrint("Beside each: your hard sets a week, last 4 weeks.")
    Gap(10)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Hard sets to reach", style = MaterialTheme.typography.titleSmall)
            FinePrint("10 or more is a good aim; fewer still counts")
        }
        SmallSquareButton("−") { save(Prefs.PUSH_SETS, (target - 1).coerceAtLeast(4)) }
        BigNumber("$target", MaterialTheme.typography.titleLarge)
        SmallSquareButton("+") { save(Prefs.PUSH_SETS, (target + 1).coerceAtMost(25)) }
    }
}

/** Tick up to eight: what's in your sessions first, then what you've done lately, then the rest by search. */
@Composable
private fun MainLiftsDialog(b: Block, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(if (b.picked) b.lifts.map { it.exercise.id } else b.suggested.map { it.id }) }
    val q = query.trim()
    val all = remember(b) {
        b.exercises.values.filter { !it.archived || it.id in b.inProgram }
            .sortedWith(compareByDescending<Exercise> { it.id in b.inProgram }.thenByDescending { b.times[it.id] ?: 0 }.thenBy { it.name })
    }
    val shown = if (q.isEmpty()) all.filter { it.id in b.inProgram || it.id in b.times || it.id in picked } else all.filter { it.name.contains(q, ignoreCase = true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogTitle("Main lifts · ${picked.size} of ${MainLifts.MOST}") },
        text = {
            Column {
                TextInput(query, { query = it }, "Search")
                Gap(8)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(shown, key = { it.id }) { e ->
                        val on = e.id in picked
                        val toggle = { picked = if (on) picked - e.id else picked + e.id }
                        val can = on || picked.size < MainLifts.MOST
                        Row(Modifier.fillMaxWidth().clickable(enabled = can, onClick = toggle), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = on, enabled = can, onCheckedChange = { toggle() })
                            Column(Modifier.weight(1f)) {
                                Text(e.name, style = MaterialTheme.typography.bodyMedium)
                                val times = b.times[e.id] ?: 0
                                FinePrint(listOfNotNull("in your sessions".takeIf { e.id in b.inProgram }, "$times in 12 weeks".takeIf { times > 0 }).joinToString(" · "))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save(Prefs.MAIN_LIFTS, picked); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
