package com.muir.bear.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Calc
import com.muir.bear.timer.RestTimer
import com.muir.bear.ui.theme.numerals
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The set to do next, in words: "Seated Row", "Set 2: 50 kg × 10". */
internal data class NextUp(val name: String, val detail: String)

/** A set just ticked that could still be rated. */
internal data class ToRate(val what: String, val set: WorkoutSet)

/**
 * The bottom of the workout page: the clock when one is running, "How hard?" for the set just done,
 * and Rest and Finish otherwise. It has its own place, so nothing above ever moves for it.
 */
@Composable
internal fun WorkoutDock(
    rest: RestTimer.State?,
    finished: RestTimer.Finished?,
    working: String?,
    next: NextUp?,
    lastTicked: ToRate?,
    onTimer: () -> Unit,
    onFinish: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    // Asked once, right after the set; gone when you tick the next one or after ten minutes.
    val toRate = lastTicked?.takeIf { now - (it.set.completedAt ?: 0L) < 10 * 60_000L && rest?.midSet != true }
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val ground = MaterialTheme.colorScheme.surfaceContainerLowest
    // The buzzer: the whole dock turns bronze for a moment (with the horn and a long buzz from the timer service).
    val buzzed = rest == null && finished != null && now - finished.at < 1_500
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(if (buzzed) primary else if (rest?.midSet == true) primary.copy(alpha = 0.16f).compositeOver(ground) else ground)
            .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f), shape)
            .then(if (Motion.animateLists) Modifier.animateContentSize(tween(240)) else Modifier),
    ) {
        if (buzzed) {
            Buzzed(next, Modifier.navigationBarsPadding())
            return@Column
        }
        if (rest != null) Drain(rest, now)
        Column(Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)) {
            toRate?.let { HowHard(it) }
            if (rest != null) Clock(rest, now, working, next, onTimer)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (rest != null) ClockButtons(rest, onFinish.takeIf { next == null && !rest.midSet }) else {
                    OutlinedButton(onClick = onTimer, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("restPill")) { Text("Rest timer") }
                    Button(onClick = onFinish, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Finish") }
                }
            }
        }
    }
}

/** Milliseconds left, smooth on the phone; in tests the page's own 4-a-second clock is enough. */
@Composable
private fun leftMs(r: RestTimer.State, now: Long): Long {
    var frameNow by remember { mutableLongStateOf(now) }
    if (Motion.animateLists) LaunchedEffect(r.endAt) { while (true) { withFrameMillis { }; frameNow = System.currentTimeMillis() } }
    return r.leftMs(maxOf(now, frameNow))
}

/** A hairline along the top of the dock that runs out with the clock. */
@Composable
private fun Drain(r: RestTimer.State, now: Long) {
    val fraction = (leftMs(r, now) / (r.totalSeconds * 1000f)).coerceIn(0f, 1f)
    Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(MaterialTheme.colorScheme.primary))
    }
}

@Composable
private fun Clock(r: RestTimer.State, now: Long, working: String?, next: NextUp?, onOpen: () -> Unit) {
    val left = leftMs(r, now)
    val secs = (left + 999) / 1000
    val hot = secs in 1..5
    // Each of the last five seconds lands with a small beat, like a shot clock running out.
    val part = (left % 1000) / 1000f
    val beat = if (hot && Motion.lively) 1f + 0.1f * part * part else 1f
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClickLabel = "Full-screen clock") { onOpen() }.testTag("restPill"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            fmtClock(secs),
            Modifier.widthIn(min = 88.dp).graphicsLayer { scaleX = beat; scaleY = beat; transformOrigin = TransformOrigin(0f, 0.5f) }.testTag("shotClock"),
            style = MaterialTheme.typography.displayMedium.numerals(),
            color = if (hot || r.midSet) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        HGap(14)
        Column(Modifier.weight(1f)) {
            val after = when {
                r.switching -> "${fmtClock(r.sideSeconds.toLong())} on the other side"
                r.work && r.side == 1 -> "Then switch sides"
                r.work && r.restSeconds > 0 -> "Then rest ${fmtClock(r.restSeconds.toLong())}"
                r.work -> next?.let { "Then ${it.name}" }
                else -> next?.detail
            }
            Text(if (r.midSet) r.phase() else if (next != null) "Rest, then" else "Rest", style = MaterialTheme.typography.bodySmall, color = muted)
            (if (r.midSet) working else next?.name)?.let { Text(it, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            after?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun RowScope.ClockButtons(r: RestTimer.State, onFinish: (() -> Unit)?) {
    val context = LocalContext.current
    val m = Modifier.weight(1f).heightIn(min = 48.dp)
    val pad = PaddingValues(horizontal = 4.dp)
    // Every set done: no need to sit the rest out.
    if (onFinish != null) {
        OutlinedButton(onClick = { RestTimer.skip(context) }, m, contentPadding = pad) { Text("Skip", maxLines = 1) }
        Button(onClick = onFinish, m, contentPadding = pad) { Text("Finish", maxLines = 1) }
        return
    }
    if (!r.midSet) listOf("−15 s" to -15, "+30 s" to 30).forEach { (label, d) ->
        OutlinedButton(onClick = { RestTimer.adjust(context, d) }, m, contentPadding = pad) { Text(label, maxLines = 1) }
    }
    // Stop: ends a hold, or a run of intervals, without going on to what's next.
    if (r.midSet || r.upNext.isNotEmpty()) OutlinedButton(onClick = { RestTimer.stop(context) }, m, contentPadding = pad) { Text("Stop", maxLines = 1) }
    FilledTonalButton(onClick = { RestTimer.skip(context) }, m, contentPadding = pad) { Text(if (r.work) "Done" else "Skip", maxLines = 1) }
}

@Composable
private fun Buzzed(next: NextUp?, modifier: Modifier) {
    val on = MaterialTheme.colorScheme.onPrimary
    Column(modifier.fillMaxWidth().padding(vertical = 22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Time", style = MaterialTheme.typography.displaySmall, color = on)
        next?.let { Text("${it.name}, ${it.detail.replaceFirstChar { c -> c.lowercase() }}", style = MaterialTheme.typography.bodyMedium, color = on) }
    }
}

private val RpeValues = listOf(6.0, 7.0, 8.0, 9.0, 10.0)

/** One tap for the set just done, or ignore it. Small circles; each one's tap area is 48 dp. */
@Composable
private fun HowHard(ask: ToRate) {
    var help by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().testTag("rpePrompt"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClickLabel = "What the numbers mean") { help = true }, contentAlignment = Alignment.CenterStart) {
            Column {
                Text("How hard?", Modifier.dotted(MaterialTheme.colorScheme.onSurfaceVariant), style = MaterialTheme.typography.bodySmall)
                Text(ask.what, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            InfoCard(help, { help = false }) {
                Text("How many more could you do?", style = MaterialTheme.typography.titleSmall)
                Gap(2)
                FinePrint("10 is nothing left. 9 is one more rep, 8 is two, 7 is three, 6 is four or more. Most working sets belong at 7 to 9.")
            }
        }
        RpeValues.forEach { v ->
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable { Graph.scope.launch { Graph.dao.updateSet(ask.set.copy(rpe = v)) } }
                    .semantics { contentDescription = "Effort ${Calc.fmt(v)}" },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(30.dp).border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f), CircleShape), contentAlignment = Alignment.Center) {
                    Text(Calc.fmt(v), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** A small card that opens next to what was tapped, and closes on a tap anywhere else. */
@Composable
internal fun InfoCard(open: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    DropdownMenu(
        expanded = open, onDismissRequest = onDismiss, shape = RoundedCornerShape(18.dp),
        containerColor = Color(0xFF1F1E1C), border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
    ) {
        Column(Modifier.width(264.dp).padding(horizontal = 16.dp, vertical = 8.dp)) { content() }
    }
}

/** A dotted line under a word: tap it for a short explanation. */
private fun Modifier.dotted(color: Color) = drawBehind {
    val y = size.height - 0.5.dp.toPx()
    drawLine(color.copy(alpha = 0.7f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 2.dp.toPx())))
}

/** The small, quiet text of the workout page. */
@Composable
internal fun FinePrint(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant, align: TextAlign? = null) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color, textAlign = align)
