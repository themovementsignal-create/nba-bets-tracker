@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.isWarmup
import com.muir.bear.data.SetKind
import com.muir.bear.domain.setScore
import com.muir.bear.domain.describeSet
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.ui.draw.alpha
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
import com.muir.bear.data.Exercise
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

/** Parses a template target like "5", "8-10", "30s", "20m" into a placeholder for the second field. */
internal fun targetPlaceholder(target: String): String = Regex("\\d+(\\.\\d+)?").find(target)?.value ?: ""

@Composable
internal fun SetRow(
    exercise: Exercise,
    set: WorkoutSet,
    label: String,
    prev: WorkoutSet?,
    above: WorkoutSet?,
    prBest: Double,
    isNext: Boolean = false,
    restAfter: Boolean = true,
    /** The sets still to do after this one in the exercise (a timed set's intervals run on into them). */
    followers: List<WorkoutSet> = emptyList(),
) {
    val bodyKg = LocalBodyKg.current
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val type = exercise.type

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

    // Placeholders: last session's numbers, else the set above in this workout, else the template target.
    // …or the starting load written in the target ("5 · 100 kg").
    val targetLoad = Regex("(\\d+(?:\\.\\d+)?)\\s*kg").find(set.target)?.groupValues?.get(1)
    val weightHint = (firstOf(prev) ?: firstOf(above))?.let { Calc.fmt(it) } ?: targetLoad ?: if (type == ExerciseType.BODYWEIGHT) "0" else ""
    val secondHint = secondOf(prev) ?: secondOf(above) ?: targetPlaceholder(set.target)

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
        val running = RestTimer.state.value
        if (!set.completed && running?.midSet == true && running.setId == set.id) {
            // Tapped during the "on" countdown: done early, straight to what's next (the other side, or rest).
            RestTimer.skip(context)
            return
        }
        if (set.completed) {
            scope.launch { dao.updateSet(build(false, weight, second).copy(completedAt = null)) }
            if (RestTimer.state.value?.setId == set.id) RestTimer.stop(context)
        } else {
            // One tap: empty fields take the previous / target values.
            if (weight.isBlank()) weight = weightHint
            if (second.isBlank()) second = secondHint
            // Timed set (bike sprint, run, hold): count the seconds down first; when they run out the
            // set is ticked and the rest starts by itself, then the next set, and so on.
            val workSecs = Calc.parseNumber(second)?.toInt() ?: 0
            // Mid-superset it's the same, without the rest: that comes after the round.
            if (type == ExerciseType.TIMED && workSecs > 0) {
                scope.launch { dao.updateSet(build(false, weight, second)) }
                thunk(context)
                val upNext = followers.map { f -> f.id to (f.seconds ?: targetPlaceholder(f.target).toDoubleOrNull()?.toInt() ?: workSecs) }
                    .filter { it.second > 0 }
                RestTimer.startWork(context, workSecs, set.id, if (restAfter) exercise.restSeconds else 0, upNext, Rounds.perSide(set.target))
                return
            }
            scope.launch { dao.updateSet(build(true, weight, second).copy(completedAt = System.currentTimeMillis())) }
            thunk(context)
            // Mid-superset: straight on to the partner exercise; the rest comes after the round.
            if (restAfter) RestTimer.start(context, exercise.restSeconds, set.id)
        }
    }

    var menu by remember { mutableStateOf(false) }
    var rpeMenu by remember { mutableStateOf(false) }
    if (rpeMenu) RpeDialog(set.rpe, onDismiss = { rpeMenu = false }) { v ->
        rpeMenu = false
        scope.launch { dao.updateSet(set.copy(rpe = v)) }
    }
    val done = set.completed
    val isPr = done && !set.isWarmup && prBest > 0 && setScore(type, set, bodyKg) > prBest
    // Ticking fills the row with bronze from left to right; a new best gets one soft shimmer.
    val fill = remember(set.id) { Animatable(if (done) 1f else 0f) }
    LaunchedEffect(done) { if (done) fill.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) else fill.snapTo(0f) }
    val wasPr = remember(set.id) { isPr }
    val shimmer = remember(set.id) { Animatable(0f) }
    LaunchedEffect(isPr) { if (isPr && !wasPr) { shimmer.snapTo(0f); shimmer.animateTo(1f, tween(1_100, easing = FastOutSlowInEasing)) } }
    val primary = MaterialTheme.colorScheme.primary
    Column {
    Row(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .drawBehind {
                val r = CornerRadius(14.dp.toPx())
                if (fill.value > 0f) drawRoundRect(primary.copy(alpha = 0.18f), size = Size(size.width * fill.value, size.height), cornerRadius = r)
                val v = shimmer.value
                if (v > 0f && v < 1f) {
                    val band = size.width * 0.35f
                    val x = -band + (size.width + band) * v
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, primary.copy(alpha = 0.45f), Color.Transparent), startX = x, endX = x + band))
                }
            }
            .then(if (isNext) Modifier.border(1.5.dp, primary, RoundedCornerShape(14.dp)) else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(SetCol)) {
            Column(
                Modifier.fillMaxWidth().clickable { menu = true }.padding(vertical = if (set.rpe != null) 4.dp else 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    label,
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    color = if (set.isWarmup) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
                )
                set.rpe?.let {
                    Text("@${Calc.fmt(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                listOf(SetKind.NORMAL to "Normal set", SetKind.WARMUP to "Warm-up", SetKind.DROP to "Drop set", SetKind.FAILURE to "To failure").forEach { (k, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; scope.launch { dao.updateSet(set.copy(kind = k)) } })
                }
                if (!set.isWarmup) {
                    DropdownMenuItem(
                        text = { Text(if (set.rpe == null) "Set effort (RPE)…" else "Effort: RPE ${Calc.fmt(set.rpe)}…") },
                        onClick = { menu = false; rpeMenu = true },
                    )
                }
                DropdownMenuItem(text = { Text("Delete set") }, onClick = { menu = false; scope.launch { dao.deleteSet(set) } })
            }
        }
        // Previous: tap to copy last session's numbers into this set.
        val copyPrev = if (prev != null) Modifier.clickable {
            weight = Calc.fmt(prev.weightKg)
            second = secondOf(prev).orEmpty()
            save(weight, second)
        } else Modifier
        if (isPr) {
            Text(
                "🏆 PR",
                Modifier.weight(1f).padding(horizontal = 4.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        } else {
            // Beat last time's set: a small bronze ▲.
            val beat = done && prev != null && !set.isWarmup && setScore(type, set, bodyKg) > setScore(type, prev, bodyKg) + 1e-9
            Row(Modifier.weight(1f).then(copyPrev).padding(horizontal = 4.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                // Last time's set, else the short target ("8-10/side"; the load is in the kg box and the header).
                val shortTarget = set.target.substringBefore(" · ").trim()
                Text(
                    prev?.let { describeSet(type, it) } ?: if (shortTarget.isNotEmpty()) shortTarget else "—",
                    Modifier.weight(1f, fill = false),
                    style = if (prev == null && shortTarget.length > 6) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (beat) Text(" ▲", style = MaterialTheme.typography.bodyMedium, color = primary, fontWeight = FontWeight.SemiBold)
            }
        }
        SetInput(weight, { weight = it; save(it, second) }, weightHint, KgCol, decimal = true, imeAction = ImeAction.Next, done = done)
        Spacer(Modifier.width(ColGap))
        SetInput(second, { second = it; save(weight, it) }, secondHint, SecondCol, decimal = type == ExerciseType.LOAD_DISTANCE, imeAction = ImeAction.Done, done = done)
        Spacer(Modifier.width(ColGap))
        Box(
            Modifier
                .size(CheckCol, 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                .clickable { toggle() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "✓",
                style = MaterialTheme.typography.titleLarge,
                color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    // A new best on a lifted set: say what moved, in one line.
    if (isPr && type == ExerciseType.WEIGHT_REPS) {
        Text(
            "est. 1RM ${Calc.fmt(halfKg(prBest))} → ${Calc.fmt(halfKg(setScore(type, set, bodyKg)))} kg",
            Modifier.padding(start = SetCol + 4.dp, bottom = 2.dp),
            style = MaterialTheme.typography.bodySmall,
            color = primary,
        )
    }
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

private val RpeValues = listOf(6.0, 7.0, 8.0, 9.0, 10.0)

/** Slim, optional effort row under a just-ticked set: one tap, or ignore it. */
@Composable
internal fun RpePrompt(set: WorkoutSet) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, top = 2.dp, bottom = 2.dp).testTag("rpePrompt"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("How hard?", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("10 = nothing left · 8 = 2 reps left", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
        }
        RpeValues.forEach { v ->
            Box(
                Modifier.padding(start = 4.dp).size(36.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp))
                    .clickable { Graph.scope.launch { Graph.dao.updateSet(set.copy(rpe = v)) } },
                contentAlignment = Alignment.Center,
            ) { Text(Calc.fmt(v), style = MaterialTheme.typography.labelLarge) }
        }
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
        modifier = Modifier.width(width).height(48.dp),
        decorationBox = { inner ->
            Box(Modifier.fillMaxSize().background(boxColor, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = textStyle.copy(color = hintColor))
                inner()
            }
        },
    )
}
