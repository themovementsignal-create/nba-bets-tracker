@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.isWarmup
import com.muir.bear.data.SetKind
import com.muir.bear.domain.filled
import com.muir.bear.domain.targetWords
import com.muir.bear.domain.describeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Rounds
import kotlin.math.roundToInt
import com.muir.bear.timer.RestTimer
import com.muir.bear.ui.theme.numerals
import kotlinx.coroutines.launch

// Column widths shared by the header row and the set rows so everything lines up.
internal val SetCol = 36.dp

internal val KgCol = 72.dp

internal val SecondCol = 64.dp

internal val CheckCol = 52.dp

internal val ColGap = 6.dp

@Composable
internal fun HeaderCell(text: String, width: Dp) {
    Text(
        text, Modifier.width(width), style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
}

internal fun fieldLabels(type: String) = when (type) {
    ExerciseType.TIMED -> "KG" to "SEC"
    ExerciseType.LOAD_DISTANCE -> "KG" to "M"
    ExerciseType.FLOORS -> "MIN" to "FLOORS"
    ExerciseType.BODYWEIGHT -> "±KG" to "REPS"
    else -> "KG" to "REPS"
}

/** The same two boxes, for a screen reader. */
private fun fieldNames(type: String) = when (type) {
    ExerciseType.TIMED -> "kilograms" to "seconds"
    ExerciseType.LOAD_DISTANCE -> "kilograms" to "metres"
    ExerciseType.FLOORS -> "minutes" to "floors"
    else -> "kilograms" to "reps"
}

/**
 * One set: its number and last time (or, in a round, the exercise's name), two boxes and the tick.
 * [rest] is what follows it, in seconds: 0 mid-round. [runsOn] = a timed set's countdown carries on into the next one.
 */
@Composable
internal fun SetRow(entry: Entry, i: Int, isNext: Boolean, inRound: Boolean, rest: Int, runsOn: Boolean, running: Boolean, onHistory: () -> Unit) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val set = entry.sets[i]
    val type = entry.type
    val prev = entry.before[i]

    fun secondOf(x: WorkoutSet?) = when (type) {
        ExerciseType.TIMED -> x?.seconds?.toString()
        ExerciseType.LOAD_DISTANCE -> x?.distanceM?.let { Calc.fmt(it) }
        else -> x?.reps?.toString()
    }

    // Stairmaster: the first box is minutes (stored as seconds), not kg.
    fun firstOf(x: WorkoutSet?): Double? =
        if (type == ExerciseType.FLOORS) x?.seconds?.let { it / 60.0 } else x?.weightKg

    var weight by remember(set.id) { mutableStateOf(Calc.fmt(firstOf(set))) }
    var second by remember(set.id) { mutableStateOf(secondOf(set).orEmpty()) }

    // What the empty boxes stand for, in grey: one tap on the tick logs exactly these.
    val hint = set.copy(weightKg = null, reps = null, seconds = null, distanceM = null).filled(type, prev, entry.shown.getOrNull(i - 1))
    val weightHint = Calc.fmt(firstOf(hint))
    val secondHint = secondOf(hint).orEmpty()

    fun build(completed: Boolean, w: String, s: String): WorkoutSet {
        val wVal = Calc.parseNumber(w)
        val sNum = Calc.parseNumber(s)
        return when (type) {
            ExerciseType.TIMED -> set.copy(weightKg = wVal, seconds = sNum?.toInt(), completed = completed)
            ExerciseType.LOAD_DISTANCE -> set.copy(weightKg = wVal, distanceM = sNum, completed = completed)
            ExerciseType.FLOORS -> set.copy(seconds = wVal?.let { (it * 60).roundToInt() }, reps = sNum?.toInt(), completed = completed)
            else -> set.copy(weightKg = wVal, reps = sNum?.toInt(), completed = completed)
        }
    }

    fun save(w: String, s: String) {
        scope.launch { dao.updateSet(build(set.completed, w, s)) }
    }

    fun toggle() {
        val live = RestTimer.state.value
        if (!set.completed && live?.midSet == true && live.setId == set.id) {
            // Tapped during the "on" countdown: done early, straight to what's next (the other side, or rest).
            RestTimer.skip(context)
            return
        }
        if (set.completed) {
            scope.launch { dao.updateSet(build(false, weight, second).copy(completedAt = null)) }
            if (RestTimer.state.value?.setId == set.id) RestTimer.stop(context)
        } else {
            if (weight.isBlank()) weight = weightHint
            if (second.isBlank()) second = secondHint
            // Timed set (bike sprint, run, hold): count the seconds down first; when they run out the
            // set is ticked and the rest starts by itself, then the next set, and so on.
            val workSecs = Calc.parseNumber(second)?.toInt() ?: 0
            if (type == ExerciseType.TIMED && workSecs > 0) {
                scope.launch { dao.updateSet(build(false, weight, second)) }
                thunk(context)
                val upNext = if (!runsOn) emptyList() else (i + 1 until entry.sets.size).filter { !entry.sets[it].completed }
                    .map { entry.sets[it].id to (entry.shown[it].seconds ?: workSecs) }.filter { it.second > 0 }
                RestTimer.startWork(context, workSecs, set.id, rest, upNext, Rounds.perSide(set.target))
                return
            }
            scope.launch { dao.updateSet(build(true, weight, second).copy(completedAt = System.currentTimeMillis())) }
            thunk(context)
            if (rest > 0) RestTimer.start(context, rest, set.id)
            // Straight on to the next: the rest from before is over, it mustn't buzz halfway through this one.
            else if (live != null && !live.midSet && live.setId != null) RestTimer.stop(context)
        }
    }

    var menu by remember { mutableStateOf(false) }
    var rpeMenu by remember { mutableStateOf(false) }
    var trend by remember { mutableStateOf(false) }
    if (rpeMenu) RpeDialog(set.rpe, onDismiss = { rpeMenu = false }) { v ->
        rpeMenu = false
        scope.launch { dao.updateSet(set.copy(rpe = v)) }
    }
    val done = set.completed
    val isRecord = set.id == entry.record
    // Ticking fills the row with bronze from left to right; a record gets one soft sweep of light.
    val fill = remember(set.id) { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(done) { if (done) fill.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) else fill.snapTo(0f) }
    val wasRecord = remember(set.id) { isRecord }
    val shine = remember(set.id) { Animatable(0f) }
    LaunchedEffect(isRecord) { if (isRecord && !wasRecord) { shine.snapTo(0f); shine.animateTo(1f, tween(450, 250, FastOutSlowInEasing)) } }
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .drawBehind {
                if (fill.value > 0f) drawRoundRect(primary.copy(alpha = 0.18f), size = Size(size.width * fill.value, size.height), cornerRadius = CornerRadius(14.dp.toPx()))
                val v = shine.value
                if (v > 0f && v < 1f) {
                    val band = size.width * 0.35f
                    val x = -band + (size.width + band) * v
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.35f), Color.Transparent), startX = x, endX = x + band))
                }
            }
            .then(if (isNext) Modifier.border(1.dp, primary.copy(alpha = 0.5f), shape) else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val mark: @Composable () -> Unit = {
            if (isRecord) { HGap(5); Trophy() } else if (entry.beat(i)) { HGap(5); SmallArrow(label = "More than last time") }
        }
        if (inRound) {
            // The exercise and what to aim for. Tap it for how it's going, and for this set's options.
            Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable { trend = true }.padding(start = 8.dp, end = 6.dp), contentAlignment = Alignment.CenterStart) {
                Column {
                    Text(entry.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val advice = entry.advice
                        val words = targetWords(type, set.target)
                        FinePrint(
                            when {
                                set.isWarmup -> "Warm-up"
                                done -> prev?.let { describeSet(type, it) } ?: words.ifEmpty { "First time" }
                                advice != null -> "Try ${Calc.fmt(advice.kg)} × ${set.target.substringBefore(" · ").trim().ifEmpty { "${advice.reps}" }}"
                                words.isNotEmpty() -> words
                                else -> prev?.let { "Last ${describeSet(type, it)}" } ?: "First time"
                            },
                            Modifier.weight(1f, fill = false),
                        )
                        if (!done && advice != null && advice.direction != 0) { HGap(5); AdviceArrow(advice) }
                        mark()
                        if (done) set.rpe?.let { FinePrint("  @${Calc.fmt(it)}", color = primary) }
                    }
                }
                TrendCard(entry, trend, { trend = false }, onHistory, onSetOptions = { trend = false; menu = true })
                SetMenu(set, menu, { menu = false }, onEffort = { menu = false; rpeMenu = true })
            }
        } else {
            Box(Modifier.width(SetCol).heightIn(min = 48.dp).clickable { menu = true }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(entry.labels[i], fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium, color = if (set.isWarmup) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
                    set.rpe?.let { Text("@${Calc.fmt(it)}", style = MaterialTheme.typography.labelSmall, color = primary) }
                }
                SetMenu(set, menu, { menu = false }, onEffort = { menu = false; rpeMenu = true })
            }
            // Previous: tap to copy last session's numbers into this set.
            val copyPrev = if (prev != null) Modifier.clickable(onClickLabel = "Copy last time") {
                weight = Calc.fmt(firstOf(prev))
                second = secondOf(prev).orEmpty()
                save(weight, second)
            } else Modifier
            Row(Modifier.weight(1f).heightIn(min = 48.dp).then(copyPrev).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                // Never done before: what this set aims for, when the sets differ (the header has it when they don't).
                val aim = set.target.substringBefore(" · ").trim().takeIf { it.isNotEmpty() && it != entry.target.substringBefore(" · ").trim() }
                Text(
                    prev?.let { describeSet(type, it) } ?: aim?.let { "Aim $it" } ?: "–",
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                mark()
            }
        }
        val what = "${entry.name}, set ${i + 1}"
        val (first, secondName) = fieldNames(type)
        SetInput(weight, { weight = it; save(it, second) }, weightHint, KgCol, decimal = true, imeAction = ImeAction.Next, done = done, label = "$what, $first")
        Spacer(Modifier.width(ColGap))
        SetInput(second, { second = it; save(weight, it) }, secondHint, SecondCol, decimal = type == ExerciseType.LOAD_DISTANCE, imeAction = ImeAction.Done, done = done, label = "$what, $secondName")
        Spacer(Modifier.width(ColGap))
        Box(
            Modifier
                .size(CheckCol, 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (done) primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { toggle() }
                .testTag("tick")
                .semantics { contentDescription = (if (done) "Undo " else if (type == ExerciseType.TIMED && !running) "Start " else "Done ") + what },
            contentAlignment = Alignment.Center,
        ) {
            if (type == ExerciseType.TIMED && !done && !running) PlayMark(muted) else TickMark(if (done) MaterialTheme.colorScheme.onPrimary else muted)
        }
    }
}

/** What kind of set it is, how hard it was, or gone. */
@Composable
private fun SetMenu(set: WorkoutSet, open: Boolean, onDismiss: () -> Unit, onEffort: () -> Unit) {
    val scope = rememberCoroutineScope()
    val dao = Graph.dao
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        listOf(SetKind.NORMAL to "Normal set", SetKind.WARMUP to "Warm-up", SetKind.DROP to "Drop set", SetKind.FAILURE to "To failure").forEach { (k, name) ->
            DropdownMenuItem(text = { Text(name) }, onClick = { onDismiss(); scope.launch { dao.updateSet(set.copy(kind = k)) } })
        }
        if (!set.isWarmup) {
            DropdownMenuItem(text = { Text(if (set.rpe == null) "Set effort (RPE)…" else "Effort: RPE ${Calc.fmt(set.rpe)}…") }, onClick = onEffort)
        }
        DropdownMenuItem(text = { Text("Delete set") }, onClick = { onDismiss(); scope.launch { dao.deleteSet(set) } })
    }
}

/** One firm buzz when a set is ticked, like a hammer landing. */
private fun thunk(context: android.content.Context) {
    runCatching {
        val v: android.os.Vibrator = if (android.os.Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as android.os.Vibrator
        }
        v.vibrate(
            if (android.os.Build.VERSION.SDK_INT >= 29) android.os.VibrationEffect.createPredefined(android.os.VibrationEffect.EFFECT_HEAVY_CLICK)
            else android.os.VibrationEffect.createOneShot(35, 255),
        )
    }
}

@Composable
private fun RpeDialog(current: Double?, onDismiss: () -> Unit, onPick: (Double?) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Effort (RPE)") },
        text = {
            Column {
                Muted("How many more reps could you have done? 10 = none, 9 = one, 8 = two, 7 = three, 6 = four or more.")
                Gap(8)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(6.0, 7.0, 7.5, 8.0, 8.5, 9.0, 9.5, 10.0).forEach { v ->
                        FilterChip(selected = v == current, onClick = { onPick(v) }, label = { Text(Calc.fmt(v)) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        dismissButton = { if (current != null) TextButton(onClick = { onPick(null) }) { Text("Clear") } },
    )
}

/** Compact filled number box (like Strong's), with the previous value as a grey placeholder. */
@Composable
private fun SetInput(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    width: Dp,
    decimal: Boolean,
    imeAction: ImeAction,
    done: Boolean,
    label: String,
) {
    // Big and light, readable at arm's length.
    val textStyle = MaterialTheme.typography.headlineSmall.numerals().copy(
        color = MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center,
        baselineShift = BaselineShift(0.05f), // these digits sit a hair low in their line: centre them in the tile
    )
    val boxColor = if (done) MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainerHighest
    val hintColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
    BasicTextField(
        value = value,
        onValueChange = { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' || it == '-' }) },
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number, imeAction = imeAction),
        modifier = Modifier.width(width).height(48.dp).semantics { contentDescription = label },
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize().background(boxColor, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = textStyle.copy(color = hintColor))
                inner()
            }
        },
    )
}
