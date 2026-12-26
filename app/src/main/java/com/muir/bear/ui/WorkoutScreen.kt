@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.FilledTonalButton
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.setScore
import com.muir.bear.domain.describeSet
import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Rounds
import com.muir.bear.timer.RestTimer
import com.muir.bear.domain.Strength
import com.muir.bear.domain.setVolume
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun WorkoutScreen(workoutId: Long, nav: Nav) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val workout by dao.workoutFlow(workoutId).collectAsState(initial = null)
    val sets by dao.setsFlow(workoutId).collectAsState(initial = emptyList())
    val exercises by dao.exercises().collectAsState(initial = emptyList())
    val rest by RestTimer.state.collectAsState()
    val finished by RestTimer.lastFinished.collectAsState()
    // Finished exercises fold to one line; tap one to open it again.
    val reopened = remember { mutableStateListOf<Long>() }
    // In a superset: the set to go to next (no rest between partners), however the last one got
    // ticked: by hand, or by its own countdown. Cleared once it's done.
    var supersetNext by remember { mutableStateOf<Long?>(null) }
    var doneBefore by remember { mutableStateOf<Set<Long>?>(null) }
    LaunchedEffect(sets) {
        if (sets.isEmpty()) return@LaunchedEffect
        val done = sets.filter { it.completed }.map { it.id }.toSet()
        val fresh = doneBefore?.let { done - it }.orEmpty().singleOrNull()
        doneBefore = done
        supersetNext?.let { id -> if (sets.firstOrNull { it.id == id }?.completed != false) supersetNext = null }
        val ticked = sets.firstOrNull { it.id == fresh && it.superset.isNotEmpty() } ?: return@LaunchedEffect
        val round = sets.filter { it.superset == ticked.superset }.groupBy { it.exerciseOrder }.toSortedMap().values.toList()
        val at = round.indexOfFirst { g -> g.any { it.id == ticked.id } }
        val open = round.map { g -> g.any { !it.completed } }
        if (!Rounds.restsAfter(open, at)) supersetNext = Rounds.next(open, at)?.let { i -> round[i].filter { !it.completed }.minBy { it.setIndex }.id }
    }
    var allExercises by remember { mutableStateOf<Map<Long, Exercise>>(emptyMap()) }
    LaunchedEffect(exercises) { allExercises = dao.allExercises().associateBy { it.id } }

    val exerciseIds = sets.map { it.exerciseId }.distinct()
    var previous by remember { mutableStateOf<Map<Long, List<WorkoutSet>>>(emptyMap()) }
    LaunchedEffect(exerciseIds) {
        previous = exerciseIds.associateWith { Actions.previousSets(it, workoutId) }
    }

    // Best score per exercise from earlier workouts, for live PR trophies.
    var bestBefore by remember { mutableStateOf<Map<Long, Double>>(emptyMap()) }
    // Effort-adjusted 1RM from the most recent session (last 6 weeks) where sets had an RPE.
    var formE1rm by remember { mutableStateOf<Map<Long, Double>>(emptyMap()) }
    LaunchedEffect(exerciseIds, allExercises.size, bodyKg) {
        val history = exerciseIds.associateWith { dao.history(it, workoutId) }
        bestBefore = exerciseIds.associateWith { id ->
            val type = allExercises[id]?.type ?: ExerciseType.WEIGHT_REPS
            history[id].orEmpty().filter { !it.set.isWarmup }.maxOfOrNull { setScore(type, it.set, bodyKg) } ?: 0.0
        }
        val since = System.currentTimeMillis() - 42 * 86_400_000L
        formE1rm = exerciseIds.mapNotNull { id ->
            if (allExercises[id]?.type != ExerciseType.WEIGHT_REPS) return@mapNotNull null
            val rated = history[id].orEmpty().filter {
                it.startedAt >= since && !it.set.isWarmup && it.set.rpe != null && (it.set.weightKg ?: 0.0) > 0 && (it.set.reps ?: 0) > 0
            }
            val last = rated.firstOrNull()?.set?.workoutId ?: return@mapNotNull null
            val e1rm = rated.filter { it.set.workoutId == last }.maxOf { Strength.e1rm(it.set.weightKg!!, it.set.reps!!, it.set.rpe) }
            id to e1rm
        }.toMap()
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }

    val listState = rememberLazyListState()
    // Drag-to-reorder: local order while dragging, saved to the database on release.
    var localOrder by remember { mutableStateOf<List<Long>?>(null) }
    var dragKey by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    var showFinish by remember { mutableStateOf(false) }
    var showDiscard by remember { mutableStateOf(false) }
    var showTimer by remember { mutableStateOf(false) }
    var restPickerFor by remember { mutableStateOf<Exercise?>(null) }
    var pickerFor by remember { mutableStateOf<PickerTarget?>(null) }
    var plateTarget by remember { mutableStateOf<Pair<Exercise, Double?>?>(null) }

    val w = workout
    Box(Modifier.fillMaxSize()) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        // The whole name (two lines if needed); the actions live in the bottom bar.
                        Text(w?.name ?: "Workout", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (w != null) {
                            val lifted = sets.filter { it.completed }.sumOf { setVolume(allExercises[it.exerciseId]?.type ?: ExerciseType.WEIGHT_REPS, it) }
                            Muted(fmtClock((now - w.startedAt) / 1000) + if (lifted > 0) " · ${fmtVolume(lifted)} lifted" else "")
                        }
                    }
                },
                navigationIcon = { BackButton { nav.back() } },
            )
        },
        // Rest and Finish at the bottom, where the thumb already is.
        bottomBar = {
            if (w != null) {
                Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)
                        .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RestPill(rest, now, Modifier.weight(1f)) { showTimer = true }
                    Button(onClick = { showFinish = true }, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Text("Finish", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        },
    ) { padding ->
        if (w == null) {
            Box(Modifier.fillMaxSize().padding(padding)) { Muted("Loading…", Modifier.padding(16.dp)) }
            return@Scaffold
        }
        // Each exercise group is identified by its first set id, which stays stable when reordered.
        val groupsById = sets.groupBy { it.exerciseOrder }.toSortedMap().values.associateBy { g -> g.minOf { it.id } }
        val dbOrder = groupsById.keys.toList()
        LaunchedEffect(dbOrder) { if (localOrder == dbOrder) localOrder = null }
        val shown = localOrder?.let { local -> local.filter { it in groupsById } + dbOrder.filter { it !in local } } ?: dbOrder
        val currentShown by rememberUpdatedState(shown)
        val currentDbOrder by rememberUpdatedState(dbOrder)

        fun handleDrag(dy: Float) {
            val key = dragKey ?: return
            val order = localOrder ?: return
            dragOffset += dy
            val visible = listState.layoutInfo.visibleItemsInfo
            val info = visible.firstOrNull { it.key == key } ?: return
            val top = info.offset + dragOffset
            val bottom = top + info.size
            val idx = order.indexOf(key)
            if (dy > 0 && idx in 0 until order.lastIndex) {
                val next = visible.firstOrNull { it.key == order[idx + 1] }
                if (next != null && bottom > next.offset + next.size / 2f) {
                    localOrder = order.toMutableList().apply { add(idx + 1, removeAt(idx)) }
                    dragOffset -= (next.offset + next.size) - (info.offset + info.size)
                }
            } else if (dy < 0 && idx > 0) {
                val prev = visible.firstOrNull { it.key == order[idx - 1] }
                if (prev != null && top < prev.offset + prev.size / 2f) {
                    localOrder = order.toMutableList().apply { add(idx - 1, removeAt(idx)) }
                    dragOffset += info.offset - prev.offset
                }
            }
            // Auto-scroll when dragging near the top or bottom edge.
            val li = listState.layoutInfo
            if (dy > 0 && bottom > li.viewportEndOffset - 160) dragOffset += listState.dispatchRawDelta(24f)
            if (dy < 0 && top < li.viewportStartOffset + 160) dragOffset += listState.dispatchRawDelta(-24f)
        }

        fun endDrag() {
            val final = localOrder
            dragKey = null
            dragOffset = 0f
            if (final != null && final != currentDbOrder) {
                scope.launch { withContext(NonCancellable) { Actions.reorderExercises(workoutId, final) } }
            } else {
                localOrder = null
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val done = sets.count { it.completed }
                val progress by animateFloatAsState(if (sets.isEmpty()) 0f else done.toFloat() / sets.size, tween(500), label = "progress")
                Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
                    }
                    HGap(10)
                    Text("$done/${sets.size} sets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            // The exercise you're on: the one you're resting in (until just after the buzzer),
            // otherwise the first with a set still to do. It's the bright card.
            val restingIn = (rest?.setId ?: finished?.takeIf { now - it.at < 2_500 }?.setId)?.let { sid ->
                shown.firstOrNull { gid -> groupsById.getValue(gid).any { it.id == sid } }
            }
            val currentGroup = restingIn ?: shown.firstOrNull { gid -> groupsById.getValue(gid).any { !it.completed } }
            // Supersets: exercises sharing a letter are done back to back, resting after the round.
            val letterOf = shown.associateWith { gid -> groupsById.getValue(gid).first().superset }
            fun members(letter: String) = shown.filter { letterOf[it] == letter }
            fun firstOpen(gid: Long) = groupsById.getValue(gid).sortedBy { it.setIndex }.firstOrNull { !it.completed }
            val currentLetter = currentGroup?.let { letterOf[it] }.orEmpty()
            // Just after the buzzer: the set to do next (the first exercise of the round in a superset).
            val buzzNextId = finished?.takeIf { now - it.at < 6_000 }?.setId?.let { sid ->
                val gid = shown.firstOrNull { g -> groupsById.getValue(g).any { it.id == sid } } ?: return@let null
                val letter = letterOf[gid].orEmpty()
                val pool = if (letter.isEmpty()) listOf(gid) else members(letter)
                if (letter.isEmpty()) {
                    val own = groupsById.getValue(gid).sortedBy { it.setIndex }
                    own.drop(own.indexOfFirst { it.id == sid } + 1).firstOrNull { !it.completed }?.id
                } else Rounds.next(pool.map { firstOpen(it) != null }, pool.indexOf(gid))?.let { firstOpen(pool[it])?.id }
            }
            val highlightSet = supersetNext ?: buzzNextId
            items(shown, key = { it }) { groupId ->
                val groupSets = groupsById.getValue(groupId)
                val ids = groupSets.map { it.id }
                // Folds once its last rest (and the buzzer) is over, so the shot clock stays in view.
                val allDone = groupSets.isNotEmpty() && groupSets.all { it.completed } &&
                    rest?.setId?.let { it in ids } != true &&
                    finished?.let { f -> f.setId?.let { it in ids } == true && now - f.at < 2_500 } != true
                // While resting, everything but the exercise you're on steps back.
                val letter = letterOf[groupId].orEmpty()
                val mates = if (letter.isEmpty()) emptyList() else members(letter)
                val bright = groupId == currentGroup || (currentLetter.isNotEmpty() && letter == currentLetter)
                val openMates = mates.map { firstOpen(it) != null }
                val lastOfRound = mates.isEmpty() || Rounds.restsAfter(openMates, mates.indexOf(groupId))
                val dim by animateFloatAsState(if (rest != null && !bright) 0.45f else 1f, tween(400), label = "dim")
                val order = groupSets.first().exerciseOrder
                val ex = allExercises[groupSets.first().exerciseId]
                val dragging = dragKey == groupId
                val itemModifier = if (dragging) {
                    Modifier.zIndex(1f).graphicsLayer { translationY = dragOffset; shadowElevation = 24f; scaleX = 1.02f; scaleY = 1.02f }
                } else if (Motion.animateLists) {
                    Modifier.animateItem()
                } else {
                    Modifier
                }
                if (ex != null && allDone && groupId !in reopened && dragKey == null) Box(itemModifier.alpha(dim)) {
                    FoldedExercise(ex, groupSets, previous[ex.id].orEmpty()) { reopened += groupId }
                } else if (ex != null) Box(itemModifier.alpha(dim)) {
                    ExerciseBlock(
                        dragHandle = Modifier.pointerInput(groupId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dragKey = groupId; dragOffset = 0f; localOrder = currentShown },
                                onDrag = { change, amount -> change.consume(); handleDrag(amount.y) },
                                onDragEnd = { endDrag() },
                                onDragCancel = { endDrag() },
                            )
                        },
                        exercise = ex,
                        sets = groupSets.sortedBy { it.setIndex },
                        previous = previous[ex.id].orEmpty(),
                        prBest = bestBefore[ex.id] ?: 0.0,
                        formE1rm = formE1rm[ex.id],
                        rest = rest,
                        finished = finished,
                        highlight = bright,
                        superset = letter,
                        partners = mates.filter { it != groupId }.mapNotNull { allExercises[groupsById.getValue(it).first().exerciseId]?.name },
                        restAfter = lastOfRound,
                        highlightSet = highlightSet,
                        // Going round: the next exercise in the superset, then the first one again.
                        roundNextLabel = if (mates.isEmpty()) null else Rounds.next(openMates, mates.indexOf(groupId))?.let { firstOpen(mates[it]) }
                            ?.let { s -> "${allExercises[s.exerciseId]?.name ?: "…"} · set ${s.setIndex + 1}" },
                        // Timed sets run on into the next one by themselves, unless a partner's turn comes first.
                        runsOn = mates.none { it != groupId && firstOpen(it) != null },
                        now = now,
                        onAddSet = { scope.launch { Actions.addSet(workoutId, order) } },
                        onSwap = { pickerFor = PickerTarget.Swap(order, ex.id) },
                        onRemove = { scope.launch { Actions.removeExercise(workoutId, order) } },
                        onMove = { delta -> scope.launch { Actions.moveExercise(workoutId, order, delta) } },
                        onPlates = { weight -> plateTarget = ex to weight },
                        onHistory = { nav.go(Screen.ExerciseDetail(ex.id)) },
                        onOpenTimer = { showTimer = true },
                        onPickRest = { restPickerFor = ex },
                    )
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton("+ Add exercise", onClick = { pickerFor = PickerTarget.Add }, secondary = true)
                    BigButton("Finish workout", onClick = { showFinish = true })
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
            onDismiss = { pickerFor = null },
            onPick = { e -> pickerFor = null; scope.launch { Actions.addExercise(workoutId, e) } },
        )
        is PickerTarget.Swap -> SwapDialog(
            exerciseId = p.exerciseId,
            onDismiss = { pickerFor = null },
            onPick = { e -> pickerFor = null; scope.launch { Actions.swapExercise(workoutId, p.order, e.id) } },
        )
        null -> {}
    }

    plateTarget?.let { (ex, weight) ->
        PlateCalcDialog(initialWeight = weight, initialBarId = ex.barId, onDismiss = { plateTarget = null })
    }
    if (showTimer) RestTimerDialog(onDismiss = { showTimer = false })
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

/** Header pill: live countdown while resting, otherwise a clock to start a timer by hand. */
@Composable
private fun RestPill(rest: RestTimer.State?, now: Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val m = modifier.heightIn(min = 52.dp).testTag("restPill")
    if (rest != null) {
        // Counting: the time left, bold, in the bronze-tinted container (WORK or rest).
        val left = ((rest.endAt - now + 999) / 1000).coerceAtLeast(0)
        FilledTonalButton(onClick = onClick, modifier = m) {
            Text("${rest.phase()} ${fmtClock(left)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    } else {
        OutlinedButton(onClick = onClick, modifier = m) { Text("⏱ Rest timer", style = MaterialTheme.typography.titleMedium) }
    }
}

@Composable
private fun ExerciseBlock(
    dragHandle: Modifier,
    exercise: Exercise,
    sets: List<WorkoutSet>,
    previous: List<WorkoutSet>,
    prBest: Double,
    formE1rm: Double?,
    rest: RestTimer.State?,
    finished: RestTimer.Finished?,
    highlight: Boolean,
    superset: String,
    partners: List<String>,
    restAfter: Boolean,
    highlightSet: Long?,
    roundNextLabel: String?,
    runsOn: Boolean,
    now: Long,
    onAddSet: () -> Unit,
    onSwap: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Unit,
    onPlates: (Double?) -> Unit,
    onHistory: () -> Unit,
    onOpenTimer: () -> Unit,
    onPickRest: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    val shape = MaterialTheme.shapes.medium
    Column(
        Modifier.fillMaxWidth()
            .bentoSurface(if (highlight) primary else glowFor(exercise.name), glowAlpha = if (highlight) 0.20f else 0.10f)
            .then(if (highlight) Modifier.border(1.dp, primary.copy(alpha = 0.25f), shape) else Modifier)
            .padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        // Long-press anywhere on this header row to pick the exercise up and drag it.
        Row(dragHandle.testTag("exerciseHeader"), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "≡",
                Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(Modifier.weight(1f).clickable { menu = true }) {
                Text(
                    exercise.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                )
                val working = sets.count { !it.isWarmup }
                val warmupOnly = sets.isNotEmpty() && sets.all { it.isWarmup }
                Text(
                    (if (warmupOnly) "Warm-up · ${sets.size} sets" else "$working sets") +
                        if (restAfter && exercise.restSeconds > 0) " · rest ${fmtClock(exercise.restSeconds.toLong())}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // The full target (e.g. "8-10/side · 40 kg") once here; rows only have room for the short part.
                sets.map { it.target.trim() }.filter { it.isNotEmpty() }.distinct().singleOrNull()?.let { t ->
                    Text("Target $t", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                }
                if (superset.isNotEmpty()) Text(
                    "Superset $superset" + if (partners.isNotEmpty()) " · with ${partners.joinToString()}" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Box {
                TextButton(onClick = { menu = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Swap exercise") }, onClick = { menu = false; onSwap() })
                    if (exercise.type == ExerciseType.WEIGHT_REPS || exercise.barId != null) {
                        DropdownMenuItem(
                            text = { Text("Plate calculator") },
                            onClick = { menu = false; onPlates(sets.lastOrNull { it.weightKg != null }?.weightKg ?: previous.firstOrNull()?.weightKg) },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Rest timer: ${if (exercise.restSeconds > 0) fmtClock(exercise.restSeconds.toLong()) else "off"}") },
                        onClick = { menu = false; onPickRest() },
                    )
                    DropdownMenuItem(text = { Text("History & PRs") }, onClick = { menu = false; onHistory() })
                    DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMove(-1) })
                    DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMove(1) })
                    DropdownMenuItem(text = { Text("Remove exercise") }, onClick = { menu = false; onRemove() })
                }
            }
        }
        // Suggested load from your recent effort ratings: reps from the plan, aiming for RPE 8.
        if (formE1rm != null) {
            val reps = sets.firstOrNull { !it.isWarmup && !it.completed }?.let { s ->
                targetPlaceholder(s.target).toDoubleOrNull()?.toInt()
            } ?: previous.firstOrNull()?.reps
            val load = reps?.let { Strength.suggestedLoad(formE1rm, it, 8.0) }
            if (reps != null && load != null && load > 0) {
                Text(
                    "Suggested: ${Calc.fmt(load)} kg × $reps @ 8",
                    Modifier.padding(start = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Gap(4)
        // Column headings (Strong-style).
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderCell("SET", SetCol)
            Text(
                "PREVIOUS", Modifier.weight(1f).padding(start = 4.dp),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val (first, second) = fieldLabels(exercise.type)
            HeaderCell(first, KgCol)
            Spacer(Modifier.width(ColGap))
            HeaderCell(second, SecondCol)
            Spacer(Modifier.width(ColGap))
            Spacer(Modifier.width(CheckCol))
        }
        var workingNumber = 0
        var workingIndex = 0
        // Just after the buzzer, the next set to do is outlined for a few seconds.
        val labels = run {
            var n = 0
            sets.map { s -> if (s.isWarmup) "W" else { n++; if (s.kind.isNotEmpty()) "$n${s.kind}" else "$n" } }
        }
        sets.forEachIndexed { i, s ->
            val label = if (s.isWarmup) "W" else { workingNumber++; if (s.kind.isNotEmpty()) "$workingNumber${s.kind}" else "$workingNumber" }
            // Warm-ups aren't matched against last session's working sets.
            val prev = if (s.isWarmup) null else (previous.getOrNull(workingIndex) ?: previous.lastOrNull())
            if (!s.isWarmup) workingIndex++
            val above = sets.getOrNull(i - 1)
            key(s.id) {
                SetRow(
                    exercise, s, label, prev, above, prBest, isNext = s.id == highlightSet, restAfter = restAfter,
                    followers = if (runsOn) sets.drop(i + 1).filter { !it.completed } else emptyList(),
                )
                // Optional effort, asked right after ticking a working set; gone once you move on.
                val askRpe = s.completed && s.rpe == null && !s.isWarmup &&
                    (exercise.type == ExerciseType.WEIGHT_REPS || exercise.type == ExerciseType.BODYWEIGHT) &&
                    sets.getOrNull(i + 1)?.completed != true &&
                    now - (s.completedAt ?: 0L) < 10 * 60_000L
                if (askRpe) RpePrompt(s)
                // In a superset, only the last exercise of the round rests; a hold shows its own countdown anywhere.
                if (rest?.setId == s.id || finished?.takeIf { now - it.at < 2_000 }?.setId == s.id || (restAfter && exercise.restSeconds > 0)) {
                    // What comes after this rest, for the shot clock and the buzzer.
                    val nextIdx = (i + 1 until sets.size).firstOrNull { !sets[it].completed }
                    val nextLabel = nextIdx?.let { j ->
                        val n = sets[j]
                        val kg = (n.weightKg ?: s.weightKg)?.let { Calc.fmt(it) }
                        val reps = n.reps ?: s.reps ?: targetPlaceholder(n.target).toIntOrNull()
                        "Set ${labels[j]}" + if (exercise.type == ExerciseType.WEIGHT_REPS && kg != null && reps != null) " · $kg kg × $reps" else ""
                    }
                    RestDivider(exercise, s, rest, finished, now, roundNextLabel ?: nextLabel, onActiveClick = onOpenTimer, onPlannedClick = onPickRest)
                }
            }
        }
        TextButton(onClick = onAddSet, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("+ Add set") }
    }
}

/** A finished exercise, folded to one line: what you did and how it compares with last time. */
@Composable
private fun FoldedExercise(exercise: Exercise, sets: List<WorkoutSet>, previous: List<WorkoutSet>, onOpen: () -> Unit) {
    val bodyKg = LocalBodyKg.current
    val type = exercise.type
    val working = sets.filter { !it.isWarmup }
    val top = working.maxByOrNull { setScore(type, it, bodyKg) }
    val prevTop = previous.filter { !it.isWarmup }.maxByOrNull { setScore(type, it, bodyKg) }
    val change = when {
        top == null || prevTop == null -> null
        type == ExerciseType.WEIGHT_REPS && (top.weightKg ?: 0.0) > (prevTop.weightKg ?: 0.0) -> "▲ ${Calc.fmt(Calc.round2((top.weightKg ?: 0.0) - (prevTop.weightKg ?: 0.0)))} kg on last time"
        setScore(type, top, bodyKg) > setScore(type, prevTop, bodyKg) + 1e-9 -> "▲ on last time"
        setScore(type, top, bodyKg) < setScore(type, prevTop, bodyKg) - 1e-9 -> "lighter than last time"
        else -> "same as last time"
    }
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().bentoSurface(glowFor(exercise.name), onOpen, glowAlpha = 0.08f).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(exercise.name, style = MaterialTheme.typography.titleMedium)
            Row {
                Text(
                    (if (working.isEmpty()) "Warm-up · ${sets.size} sets" else "${working.size} sets") + (top?.let { " · best ${describeSet(type, it)}" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                change?.let {
                    Text(" · $it", style = MaterialTheme.typography.bodySmall, color = if (it.startsWith("▲")) primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Canvas(Modifier.size(26.dp)) {
            drawCircle(Color(0xFF332B1F))
            val w = size.width
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.30f, w * 0.52f); lineTo(w * 0.45f, w * 0.66f); lineTo(w * 0.71f, w * 0.38f)
            }
            drawPath(path, primary, style = Stroke(w * 0.1f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
}

/**
 * Lets the UI test switch off list-item move animations: they start inside a layout pass, which
 * the Compose test clock can't handle (issuetracker.google.com/issues/325299275). Always on in the app.
 */
object Motion {
    /** Off in tests: animations keep Compose busy and make UI tests flaky. */
    @Volatile var animateLists = true
    /** When the current screen opened: cards only animate in just after that, never on scroll. */
    @Volatile var openedAt = 0L
    /** Cards animated since then, for a small stagger. */
    @Volatile var risen = 0

    fun screenOpened() { openedAt = android.os.SystemClock.uptimeMillis(); risen = 0 }
    fun justOpened(windowMs: Long = 900): Boolean = animateLists && android.os.SystemClock.uptimeMillis() - openedAt < windowMs
}
