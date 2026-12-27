@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.Spacer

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
import androidx.compose.ui.window.DialogProperties
import com.muir.bear.Graph
import com.muir.bear.data.Exercise
import com.muir.bear.data.WorkoutSet
import com.muir.bear.timer.RestTimer
import com.muir.bear.ui.theme.numerals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the clock is counting, in a word or two. */
internal fun RestTimer.State.phase(): String = when {
    switching -> "Switch sides"
    work && side > 0 -> "Side $side of 2"
    work -> "Work"
    else -> "Rest"
}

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

private val restPresets = listOf(30, 45, 60, 90, 120, 150, 180, 240, 300)

/**
 * The big timer. Running: the whole screen, a thin ring and numbers you can read from the floor.
 * Otherwise: start one by hand, and choose what it sounds like.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RestTimerDialog(next: NextUp? = null, onDismiss: () -> Unit) {
    val rest by RestTimer.state.collectAsState()
    val r = rest
    if (r != null) Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) { BigClock(r, next, onDismiss) }
    else Dialog(onDismissRequest = onDismiss) {
        val context = LocalContext.current
        Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Rest timer", style = MaterialTheme.typography.titleLarge)
                Gap(16)
                Muted("Start one:")
                Gap(12)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    restPresets.forEach { s ->
                        OutlinedButton(onClick = { RestTimer.start(context, s, null); onDismiss() }) { Text(fmtClock(s.toLong())) }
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

@Composable
private fun BigClock(r: RestTimer.State, next: NextUp?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(100) } }
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    val primary = MaterialTheme.colorScheme.primary
    val left = r.leftMs(now)
    val fraction = (left / (r.totalSeconds * 1000f)).coerceIn(0f, 1f)
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 5.dp.toPx()
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(track, 0f, 360f, false, Offset(stroke / 2, stroke / 2), arcSize, style = Stroke(stroke))
                    drawArc(primary, -90f, 360f * fraction, false, Offset(stroke / 2, stroke / 2), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(r.phase(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        fmtClock((left + 999) / 1000), style = MaterialTheme.typography.displayLarge.numerals().copy(fontSize = 96.sp, lineHeight = 104.sp),
                        color = if (r.midSet) primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Muted("of ${fmtClock(r.totalSeconds.toLong())}")
                }
            }
            Gap(28)
            next?.let {
                Text(it.name, style = MaterialTheme.typography.titleLarge)
                Muted(it.detail)
            }
            Gap(28)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!r.midSet) {
                    OutlinedButton(onClick = { RestTimer.adjust(context, -15) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("−15 s") }
                    OutlinedButton(onClick = { RestTimer.adjust(context, 30) }, modifier = Modifier.weight(1f).heightIn(min = 56.dp)) { Text("+30 s") }
                }
                FilledTonalButton(
                    onClick = { RestTimer.skip(context); if (RestTimer.state.value == null) onDismiss() },
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                ) { Text(if (r.work) "Done" else "Skip") }
            }
            Gap(12)
            TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Back to the workout") }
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
                FinePrint("90 s or more suits most lifts, 2 to 3 min your heaviest.")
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
