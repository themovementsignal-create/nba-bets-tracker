@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.WorkoutSet
import com.muir.bear.timer.RestTimer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The screen edge glows bronze for a moment when rest runs out. */
@Composable
internal fun BuzzerGlow(finished: RestTimer.Finished?) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(finished?.at) {
        val f = finished ?: return@LaunchedEffect
        if (System.currentTimeMillis() - f.at > 2_000) return@LaunchedEffect
        a.snapTo(1f)
        a.animateTo(0f, tween(1_300, easing = FastOutSlowInEasing))
    }
    val primary = MaterialTheme.colorScheme.primary
    if (a.value > 0f) Canvas(Modifier.fillMaxSize()) {
        drawRect(primary.copy(alpha = 0.9f * a.value), style = Stroke(4.dp.toPx()))
        drawRect(primary.copy(alpha = 0.25f * a.value), style = Stroke(28.dp.toPx()))
    }
}

/**
 * Between sets. Planned: a slim "1:30" pill. After the set above is ticked: a shot clock, with big
 * numbers, a draining bar and what's next; the last five seconds count in bronze. When it runs out,
 * the buzzer: a bronze "TIME" flash (with the horn and a long buzz from the timer service).
 */
@Composable
internal fun RestDivider(
    exercise: Exercise,
    set: WorkoutSet,
    rest: RestTimer.State?,
    finished: RestTimer.Finished?,
    now: Long,
    nextLabel: String?,
    onActiveClick: () -> Unit,
    onPlannedClick: () -> Unit,
) {
    val context = LocalContext.current
    val activeRest = rest?.takeIf { it.setId == set.id }
    val justBuzzed = finished?.takeIf { it.setId == set.id && now - it.at < 2_000 }
    when {
        activeRest != null -> ShotClock(activeRest, now, nextLabel, onActiveClick)
        justBuzzed != null -> BuzzerFlash(justBuzzed, now, nextLabel)
        else -> Box(
            Modifier.fillMaxWidth().height(30.dp).clickable { onPlannedClick() },
            contentAlignment = Alignment.Center,
        ) {
            val track = MaterialTheme.colorScheme.outlineVariant
            Canvas(Modifier.fillMaxWidth().height(2.dp)) {
                drawLine(track, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2f, cap = StrokeCap.Round)
            }
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    fmtClock(exercise.restSeconds.toLong()),
                    Modifier.padding(horizontal = 10.dp, vertical = 1.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (set.completed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ShotClock(r: RestTimer.State, now: Long, nextLabel: String?, onOpen: () -> Unit) {
    val context = LocalContext.current
    // Smooth ticking on the phone; in tests the screen's own 4-a-second clock is enough.
    var frameNow by remember { mutableLongStateOf(now) }
    if (Motion.animateLists) LaunchedEffect(r.endAt) { while (true) { withFrameMillis { }; frameNow = System.currentTimeMillis() } }
    val t = maxOf(now, frameNow)
    val remainingMs = (r.endAt - t).coerceAtLeast(0)
    val fraction = (remainingMs / (r.totalSeconds * 1000f)).coerceIn(0f, 1f)
    val secs = (remainingMs + 999) / 1000
    val hot = secs in 1..5
    // Each of the last five seconds lands with a small pulse, like a shot clock running out.
    val withinSecond = (remainingMs % 1000) / 1000f
    val pulse = if (hot) 1f + 0.12f * withinSecond * withinSecond else 1f
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(18.dp)
    // Work (the "on" part of a timed set) is bronze-tinted with a bronze clock; rest stays dark.
    val work = r.work
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .clip(shape)
            .background(if (work) primary.copy(alpha = 0.14f) else Color(0xFF141413))
            .border(if (work) 1.5.dp else 1.dp, primary.copy(alpha = if (work) 0.9f else 0.25f), shape)
            .clickable { onOpen() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (work) "WORK" else "REST", Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp, fontWeight = FontWeight.SemiBold,
                color = if (work) primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val upcoming = if (work) (if (r.restSeconds > 0) "then rest ${fmtClock(r.restSeconds.toLong())}" else null) else nextLabel?.let { "Next: $it" }
            upcoming?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
        }
        Text(
            fmtClock(secs),
            Modifier.align(Alignment.CenterHorizontally).graphicsLayer { scaleX = pulse; scaleY = pulse }.testTag("shotClock"),
            style = MaterialTheme.typography.displayMedium,
            color = if (hot || work) primary else MaterialTheme.colorScheme.onSurface,
        )
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(primary))
        }
        Gap(12)
        // Gym-floor sized: every action is a full-height button, not a small link.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val mod = Modifier.weight(1f).heightIn(min = 48.dp)
            val pad = PaddingValues(horizontal = 4.dp)
            if (!work) listOf("−15 s" to -15, "+30 s" to 30).forEach { (label, d) ->
                OutlinedButton(onClick = { RestTimer.adjust(context, d) }, mod, contentPadding = pad) { Text(label, maxLines = 1) }
            }
            FilledTonalButton(onClick = { RestTimer.skip(context) }, mod, contentPadding = pad) { Text(if (work) "Done" else "Skip", maxLines = 1) }
            if (work || r.upNext.isNotEmpty()) {
                OutlinedButton(onClick = { RestTimer.stop(context) }, mod, contentPadding = pad) { Text("Stop", maxLines = 1) }
            }
        }
    }
}

/** The buzzer: a bronze card that says it's time, then fades. */
@Composable
private fun BuzzerFlash(f: RestTimer.Finished, now: Long, nextLabel: String?) {
    // Timed off the real clock: full for 1.1 s, then fades over 0.4 s.
    var frameNow by remember { mutableLongStateOf(now) }
    if (Motion.animateLists) LaunchedEffect(f.at) { while (true) { withFrameMillis { }; frameNow = System.currentTimeMillis() } }
    val age = maxOf(now, frameNow) - f.at
    if (age >= 1_500) return
    val alpha = if (age < 1_100) 1f else 1f - (age - 1_100) / 400f
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { this.alpha = alpha }
            .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary).padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("TIME", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = onPrimary, letterSpacing = 4.sp)
        nextLabel?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = onPrimary) }
    }
}

private val restPresets = listOf(30, 45, 60, 90, 120, 150, 180, 240, 300)

/** Big rest timer: ring countdown with −15 / +15 / Skip, or presets to start one by hand. */
@Composable
fun RestTimerDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val rest by RestTimer.state.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(100) } }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val gold = MaterialTheme.colorScheme.primary
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (rest?.work == true) "Work" else "Rest timer", style = MaterialTheme.typography.titleLarge)
                Gap(16)
                val r = rest
                if (r != null) {
                    val remainingMs = (r.endAt - now).coerceAtLeast(0)
                    val fraction = (remainingMs / (r.totalSeconds * 1000f)).coerceIn(0f, 1f)
                    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        Canvas(Modifier.fillMaxSize()) {
                            val stroke = 16.dp.toPx()
                            val inset = stroke / 2
                            val arcSize = Size(size.width - stroke, size.height - stroke)
                            drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
                            drawArc(gold, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(fmtClock((remainingMs + 999) / 1000), style = MaterialTheme.typography.displayMedium)
                            Muted("of ${fmtClock(r.totalSeconds.toLong())}")
                        }
                    }
                    Gap(20)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        FilledTonalButton(onClick = { RestTimer.adjust(context, -15) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("−15s") }
                        FilledTonalButton(onClick = { RestTimer.adjust(context, 15) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("+15s") }
                    }
                    Gap(12)
                    BigButton(if (r.work) "Done" else "Skip", onClick = { RestTimer.skip(context); if (RestTimer.state.value == null) onDismiss() })
                } else {
                    Muted("No rest running. Start one:")
                    Gap(12)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        restPresets.forEach { s ->
                            OutlinedButton(onClick = { RestTimer.start(context, s, null) }) { Text(fmtClock(s.toLong())) }
                        }
                    }
                }
                Gap(16)
                // The buzzer: arena horn (default), a beep, or just the buzz.
                var sound by remember { mutableStateOf(RestTimer.sound) }
                Muted("When rest ends")
                Gap(6)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RestTimer.Sound.entries.forEach { snd ->
                        FilterChip(
                            selected = sound == snd,
                            onClick = {
                                sound = snd
                                RestTimer.sound = snd
                                Graph.scope.launch { Graph.dao.putSetting(com.muir.bear.data.Setting(com.muir.bear.data.Settings.REST_SOUND, snd.id)) }
                                if (snd == RestTimer.Sound.HORN) com.muir.bear.timer.Buzzer.horn(context)
                            },
                            label = { Text(snd.label) },
                        )
                    }
                }
                Gap(8)
                TextButton(onClick = onDismiss) { Text("Close") }
            }
        }
    }
}

/** Choose the rest time after each set of an exercise (saved on the exercise). */
@Composable
internal fun RestPickerDialog(exercise: Exercise, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rest after each set") },
        text = {
            Column {
                Muted(exercise.name)
                Gap(12)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    (listOf(0) + restPresets).forEach { s ->
                        val label = if (s == 0) "Off" else fmtClock(s.toLong())
                        val pick: () -> Unit = {
                            Graph.scope.launch { Graph.dao.updateExercise(exercise.copy(restSeconds = s)) }
                            onDismiss()
                        }
                        if (exercise.restSeconds == s) Button(onClick = pick) { Text(label) } else OutlinedButton(onClick = pick) { Text(label) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
