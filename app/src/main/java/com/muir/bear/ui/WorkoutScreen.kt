@file:OptIn(ExperimentalMaterial3Api::class)

package com.muir.bear.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.Workout
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.WorkoutFlow
import com.muir.bear.domain.setVolume
import com.muir.bear.timer.RestTimer
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The session you're in. What you're on is always on top; the rest waits below in one-liners and
 * what's done folds away underneath. The order comes from the saved sets ([WorkoutFlow]), so
 * leaving and coming back never loses your place. The clock lives in the dock ([WorkoutDock]).
 */
@Composable
fun WorkoutScreen(workoutId: Long, nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val workout by dao.workoutFlow(workoutId).collectAsState(initial = null)
    val savedSets by dao.setsFlow(workoutId).collectAsState(initial = null)
    val library by dao.exercises().collectAsState(initial = emptyList())
    val rest by RestTimer.state.collectAsState()
    val finished by RestTimer.lastFinished.collectAsState()

    // Archived exercises too: one can still be in this workout. And what earlier sessions say about each.
    var known by remember { mutableStateOf<Map<Long, Exercise>?>(null) }
    LaunchedEffect(library) { known = dao.allExercises().associateBy { it.id } }
    var past by remember { mutableStateOf<Map<Long, Past>?>(null) }
    val inIt = savedSets?.map { it.exerciseId }?.distinct()?.mapNotNull { id -> known?.get(id)?.let { id to it.type } }
    LaunchedEffect(inIt, bodyKg) {
        if (inIt == null || known == null) return@LaunchedEffect
        val now = System.currentTimeMillis()
        past = inIt.associate { (id, type) -> id to Past(dao.history(id, workoutId), type, bodyKg, now) }
    }

    val sets = savedSets.orEmpty()
    val entries = remember(sets, known, past, bodyKg) {
        val seen = past ?: return@remember emptyList()
        sets.groupBy { it.exerciseOrder }.toSortedMap().values.mapNotNull { g ->
            val ex = known?.get(g.first().exerciseId) ?: return@mapNotNull null
            Entry(ex, g.sortedBy { it.setIndex }, seen[ex.id] ?: Past(emptyList(), ex.type, bodyKg, 0), bodyKg)
        }
    }
    val byId = remember(entries) { entries.associateBy { it.id } }
    val blocks = remember(entries) { WorkoutFlow.blocks(entries.map { it.group }) }
    fun of(b: WorkoutFlow.Block) = b.ids.map(byId::getValue)
    fun entryOf(setId: Long?) = setId?.let { id -> entries.firstOrNull { e -> e.sets.any { it.id == id } } }

    // What's on top. When it's finished it stays a moment, so you see the last tick land, then the next slides up.
    val listState = rememberLazyListState()
    val dueId = WorkoutFlow.current(blocks)?.id
    var topId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(dueId, past != null) {
        if (past == null || topId == dueId) return@LaunchedEffect
        if (blocks.firstOrNull { it.id == topId }?.finished == true) delay(SETTLE_MS)
        val first = topId == null
        topId = dueId
        if (!first) listState.requestScrollToItem(0)
    }
    val top = blocks.firstOrNull { it.id == topId } ?: WorkoutFlow.current(blocks)

    var showFinish by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }
    var restPickerFor by remember { mutableStateOf<Exercise?>(null) }
    var pickerFor by remember { mutableStateOf<PickerTarget?>(null) }
    var platesFor by remember { mutableStateOf<Entry?>(null) }
    // The waiting one-liner showing its two buttons, and finished exercises opened again.
    var opened by remember { mutableStateOf<Long?>(null) }
    val reopened = remember { mutableStateListOf<Long>() }
    // Done again after more work: folded, like the first time.
    LaunchedEffect(blocks) { reopened.removeAll { id -> blocks.none { it.id == id && it.finished } } }

    /** Saves, even if you leave the page straight after the tap. */
    fun save(act: suspend () -> Unit) { scope.launch { withContext(NonCancellable) { act() } } }

    val acts = WorkoutActs(
        addSet = { es -> save { Actions.addRound(workoutId, es.map { it.order }) } },
        swap = { pickerFor = PickerTarget.Swap(it.order, it.exercise.id) },
        remove = { save { Actions.removeExercise(workoutId, it.order) } },
        takeOut = { save { Actions.setSuperset(workoutId, listOf(it.id), "") } },
        split = { b -> save { Actions.setSuperset(workoutId, b.ids, "") } },
        later = { b -> save { Actions.reorderExercises(workoutId, WorkoutFlow.doLater(blocks, b.id)) } },
        plates = { platesFor = it },
        history = { nav.go(Screen.ExerciseDetail(it.exercise.id)) },
        pickRest = { restPickerFor = it },
    )

    // For the dock: what comes after this rest (or after the countdown that's on), and the set just done.
    val runningId = rest?.takeIf { it.midSet }?.setId
    val next = remember(entries, runningId) {
        val then = if (runningId == null) blocks else WorkoutFlow.blocks(entries.map { e -> e.group.copy(done = e.sets.map { it.completed || it.id == runningId }) })
        WorkoutFlow.current(then)?.let { b ->
            WorkoutFlow.next(b)?.let { t ->
                val e = byId.getValue(t.groupId)
                val label = if (b.isRound) "Round ${t.round + 1}" else if (e.sets[t.round].isWarmup) "Warm-up" else "Set ${e.labels[t.round]}"
                NextUp(e.name, label + e.plan(t.round).let { if (it.isEmpty()) "" else ": $it" })
            }
        }
    }
    val lastTicked = remember(entries) {
        sets.filter { it.completed && it.completedAt != null }.maxByOrNull { it.completedAt!! }
            ?.takeIf { it.rpe == null && !it.isWarmup }
            ?.let { s -> entryOf(s.id)?.takeIf { it.type == ExerciseType.WEIGHT_REPS || it.type == ExerciseType.BODYWEIGHT }?.let { e -> ToRate("${e.name}, set ${e.labels[e.sets.indexOfFirst { it.id == s.id }]}", s) } }
    }

    val w = workout
    val ready = w != null && past != null
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            // The dock rides above the keyboard, so the clock stays in view while you type.
            Modifier.imePadding(),
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            Column {
                                Text(w?.name ?: "Workout", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (w != null) Elapsed(w, sets.filter { it.completed }.sumOf { setVolume(known?.get(it.exerciseId)?.type ?: ExerciseType.WEIGHT_REPS, it) }, entries.count { it.record != null })
                            }
                        },
                        navigationIcon = { BackButton { nav.back() } },
                    )
                    if (ready) Progress(sets.count { it.completed }, sets.size)
                }
            },
            bottomBar = {
                if (ready) WorkoutDock(rest, finished, entryOf(rest?.setId)?.name, next, lastTicked, onTimer = { showTimer = true }, onFinish = { showFinish = true })
            },
        ) { padding ->
            if (!ready) return@Scaffold
            // Long-press and drag puts what's still to do in another order.
            val open = blocks.filter { !it.finished || it.id == top?.id }.let { o -> listOfNotNull(top) + o.filter { it.id != top?.id } }
            val drag = rememberBlockDrag(listState, open.map { it.id }) { order -> save { Actions.reorderExercises(workoutId, WorkoutFlow.reorder(blocks, order)) } }
            val inOrder = drag.order(open.map { it.id }).mapNotNull { id -> open.firstOrNull { it.id == id } }
            val done = blocks.filter { it.finished && it.id != top?.id }

            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (top == null) item(key = "all-done") { NothingLeft(empty = entries.isEmpty()) }
                @Composable
                fun Open(b: WorkoutFlow.Block, moving: Modifier) = Box(moving) {
                    val handle = drag.handle(b.id)
                    if (b.id == top?.id) BlockCard(b, of(b), active = true, runningId, canWait = open.size > 1, acts, handle)
                    else WaitingRow(
                        b, of(b), open = opened == b.id,
                        together = top?.takeIf { !it.finished }?.let { t -> if (t.isRound) "Add to this round" else "Do with ${of(t).single().name}" },
                        handle, onTap = { opened = if (opened == b.id) null else b.id },
                        onNow = { opened = null; save { Actions.reorderExercises(workoutId, WorkoutFlow.doNow(blocks, b.id)) } },
                        onTogether = {
                            opened = null
                            top?.let { t ->
                                val letter = t.groups.first().letter.ifEmpty { WorkoutFlow.freeLetter(entries.map { it.letter }) }
                                save { Actions.setSuperset(workoutId, t.ids + b.ids, letter, WorkoutFlow.joined(blocks, t, b)) }
                            }
                        },
                    )
                }
                // One run of items, heading included, so a card being dragged past the heading stays the same card.
                val rows: List<WorkoutFlow.Block?> = if (top == null || inOrder.size < 2) inOrder else listOf(inOrder.first(), null) + inOrder.drop(1)
                items(rows, key = { it?.id ?: "Up next" }) { b -> if (b == null) Heading("Up next") else Open(b, drag.moving(b.id, this)) }
                if (done.isNotEmpty()) item(key = "Done") { Heading("Done") }
                items(done, key = { it.id }) { b ->
                    Box(drag.moving(b.id, this)) {
                        if (b.id in reopened) BlockCard(b, of(b), active = false, runningId, canWait = false, acts) { reopened -= b.id }
                        else DoneRow(b, of(b)) { reopened += b.id }
                    }
                }
                item(key = "end") {
                    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        BigButton("+ Add exercise", onClick = { pickerFor = PickerTarget.Add }, secondary = true)
                        // While the clock is on, the dock has no room for Finish.
                        if (rest != null) BigButton("Finish workout", onClick = { showFinish = true }, secondary = true)
                        DangerTextButton("Discard workout") { showDiscard = true }
                    }
                }
            }
        }
        // Rest over: the screen edge glows bronze for a moment, with the horn and a long buzz.
        BuzzerGlow(finished)
    }

    when (val p = pickerFor) {
        PickerTarget.Add -> ExercisePickerDialog(
            title = "Add exercise",
            pinned = rememberBlock()?.worthAdding().orEmpty(),
            onDismiss = { pickerFor = null },
            onPick = { e -> pickerFor = null; save { Actions.addExercise(workoutId, e) } },
        )
        is PickerTarget.Swap -> SwapDialog(
            exerciseId = p.exerciseId,
            onDismiss = { pickerFor = null },
            onPick = { e -> pickerFor = null; save { Actions.swapExercise(workoutId, p.order, e.id) } },
        )
        null -> {}
    }

    platesFor?.let { e -> PlateCalcDialog(initialWeight = e.nextKg ?: e.sets.lastOrNull { it.weightKg != null }?.weightKg, initialBarId = e.exercise.barId, onDismiss = { platesFor = null }) }
    if (showTimer) RestTimerDialog(next, onDismiss = { showTimer = false })
    restPickerFor?.let { ex -> RestPickerDialog(ex, onDismiss = { restPickerFor = null }) }

    if (showFinish) {
        FinishDialog(
            unfinished = sets.count { !it.completed },
            onDismiss = { showFinish = false },
            onFinish = { rpe, notes ->
                showFinish = false
                RestTimer.stop(context)
                // Finish first, then navigate (leaving the screen would cancel the work).
                scope.launch {
                    withContext(NonCancellable) { Actions.finishWorkout(workoutId, rpe, notes) }
                    nav.replace(Screen.WorkoutDetail(workoutId))
                }
            },
        )
    }
    if (showDiscard) {
        ConfirmDialog(
            title = "Discard workout?",
            text = "This deletes this workout and all its sets.",
            confirm = "Discard",
            onConfirm = {
                RestTimer.stop(context)
                scope.launch {
                    withContext(NonCancellable) { Actions.discardWorkout(workoutId) }
                    nav.back()
                }
            },
            onDismiss = { showDiscard = false },
        )
    }
}

private sealed interface PickerTarget {
    data object Add : PickerTarget
    data class Swap(val order: Int, val exerciseId: Long) : PickerTarget
}

/** "8:49 · 480 kg lifted", and a small trophy once something is a record. */
@Composable
private fun Elapsed(w: Workout, lifted: Double, records: Int) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Muted(fmtClock((now - w.startedAt) / 1000) + if (lifted > 0) " · ${fmtVolume(lifted)} lifted" else "")
        if (records > 0) { HGap(8); Trophy(); if (records > 1) { HGap(3); FinePrint("$records") } }
    }
}

@Composable
private fun Progress(done: Int, all: Int) {
    val share by animateFloatAsState(if (all == 0) 0f else done.toFloat() / all, tween(450), label = "progress")
    Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(share).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
        }
        HGap(10)
        FinePrint("$done/$all sets")
    }
}

@Composable
private fun Heading(text: String) = FinePrint(text, Modifier.padding(start = 6.dp, top = 10.dp, bottom = 2.dp))

@Composable
private fun NothingLeft(empty: Boolean) = Column(Modifier.fillMaxWidth().bentoSurface(MaterialTheme.colorScheme.primary).padding(16.dp)) {
    Text(if (empty) "Nothing here yet" else "Every set done", style = MaterialTheme.typography.titleLarge)
    FinePrint(if (empty) "Add your first exercise below." else "Tap Finish when you're ready.")
}

/** Long-press and drag to reorder. The new order shows while you drag and is saved when you let go. */
private class BlockDrag(private val list: LazyListState, private val saved: () -> List<Long>, private val onDrop: (List<Long>) -> Unit) {
    private var key by mutableStateOf<Long?>(null)
    private var offset by mutableFloatStateOf(0f)
    private var local by mutableStateOf<List<Long>?>(null)

    fun order(ids: List<Long>): List<Long> = local?.let { l -> l.filter { it in ids } + ids.filter { it !in l } } ?: ids

    /** The saved order has changed: from here on it's the one shown. */
    fun caughtUp() { if (key == null) local = null }

    fun handle(id: Long): Modifier = Modifier.pointerInput(id) {
        detectDragGesturesAfterLongPress(
            onDragStart = { key = id; offset = 0f; local = saved() },
            onDrag = { change, amount -> change.consume(); drag(amount.y) },
            onDragEnd = { drop() },
            onDragCancel = { drop() },
        )
    }

    /** The one being dragged floats above the others; the rest glide to their places. */
    fun moving(id: Long, scope: LazyItemScope): Modifier = when {
        key == id -> Modifier.zIndex(1f).graphicsLayer { translationY = offset; shadowElevation = 24f; scaleX = 1.02f; scaleY = 1.02f }
        Motion.animateLists -> with(scope) { Modifier.animateItem(fadeInSpec = tween(240), placementSpec = tween(420), fadeOutSpec = tween(160)) }
        else -> Modifier
    }

    private fun drag(dy: Float) {
        val id = key ?: return
        val order = local ?: return
        offset += dy
        val visible = list.layoutInfo.visibleItemsInfo
        val info = visible.firstOrNull { it.key == id } ?: return
        val top = info.offset + offset
        val bottom = top + info.size
        val at = order.indexOf(id)
        if (dy > 0 && at in 0 until order.lastIndex) {
            val next = visible.firstOrNull { it.key == order[at + 1] }
            if (next != null && bottom > next.offset + next.size / 2f) {
                local = order.toMutableList().apply { add(at + 1, removeAt(at)) }
                offset -= (next.offset + next.size) - (info.offset + info.size)
            }
        } else if (dy < 0 && at > 0) {
            val prev = visible.firstOrNull { it.key == order[at - 1] }
            if (prev != null && top < prev.offset + prev.size / 2f) {
                local = order.toMutableList().apply { add(at - 1, removeAt(at)) }
                offset += info.offset - prev.offset
            }
        }
        // Scroll along when dragging near the top or bottom edge.
        val li = list.layoutInfo
        if (dy > 0 && bottom > li.viewportEndOffset - 160) offset += list.dispatchRawDelta(24f)
        if (dy < 0 && top < li.viewportStartOffset + 160) offset += list.dispatchRawDelta(-24f)
    }

    private fun drop() {
        val final = local
        key = null
        offset = 0f
        if (final != null && final != saved()) onDrop(final) else local = null
    }
}

@Composable
private fun rememberBlockDrag(list: LazyListState, ids: List<Long>, onDrop: (List<Long>) -> Unit): BlockDrag {
    val saved by rememberUpdatedState(ids)
    val dropped by rememberUpdatedState(onDrop)
    val drag = remember(list) { BlockDrag(list, { saved }, { dropped(it) }) }
    LaunchedEffect(ids) { drag.caughtUp() }
    return drag
}
