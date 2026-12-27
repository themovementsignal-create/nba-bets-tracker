package com.muir.bear.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.muir.bear.domain.ChartScale
import com.muir.bear.domain.Readiness
import com.muir.bear.ui.theme.BearColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.abs

// Every chart in the app is one of these, drawn by hand so there's no chart library to carry. One look: thin
// bronze lines, faint lines at round numbers, the latest point marked. A chart draws itself in once, when it first
// comes into view. To read it, tap it or slide sideways: the number and its date appear above your finger.

/** How a [ChartLine] is drawn: the main one with a soft fill, a thinner one beside it, or only its points. */
enum class LineLook { MAIN, THIN, DOTS }

/** [marks]: points to ring, by their place in [points]. [name] is for the key and the read-out. */
data class ChartLine(
    val points: List<Pair<Float, Float>>, val color: Color, val name: String = "",
    val look: LineLook = LineLook.MAIN, val marks: Set<Int> = emptySet(),
)

/** A shaded stretch: your normal range. */
data class ChartBand(val low: Float, val high: Float, val name: String)

fun levelColor(level: Readiness.Level?): Color = when (level) {
    Readiness.Level.GOOD -> BearColors.Good
    Readiness.Level.NEUTRAL -> BearColors.Fair
    Readiness.Level.POOR -> BearColors.Red
    null -> Color(0xFF6A6761)
}

/** Days (epoch) as x, dates as text. */
private val dayText: (Float) -> String = { fmtDay(it.toLong()) }

/**
 * Lines over time. [value] writes a number with its unit, [at] a place along the bottom. [range] fixes the stretch
 * shown, so a gap in training shows as a gap. [target] is a dashed line with its name. [replay]: draws again when it changes.
 * [tap] false: only sliding reads it, because the card around it opens something.
 */
@Composable
fun TrendChart(
    lines: List<ChartLine>,
    modifier: Modifier = Modifier,
    value: (Float) -> String,
    at: (Float) -> String = dayText,
    range: ClosedFloatingPointRange<Float>? = null,
    target: Pair<Float, String>? = null,
    band: ChartBand? = null,
    height: Dp = 150.dp,
    replay: Any? = null,
    tap: Boolean = true,
    empty: String = "No data yet",
) {
    val all = lines.flatMap { it.points }
    val xs = remember(lines) { all.map { it.first }.distinct().sorted() }
    if (xs.size < 2) {
        FinePrint(if (xs.isEmpty()) empty else "One entry so far. The line starts with the next one.", modifier.padding(vertical = 12.dp))
        return
    }
    val x0 = range?.start ?: xs.first()
    val x1 = maxOf(range?.endInclusive ?: xs.last(), x0 + 1e-3f)
    val data = all.map { it.second } + listOfNotNull(band?.low, band?.high)
    // A goal far off the page would squash the line flat, so then it's only pointed at.
    val near = target != null && ChartScale.worthShowing(data.min(), data.max(), target.first)
    val scale = rememberScale(if (near) data + target.first else data)
    val look = rememberLook()
    val ends = remember(x0, x1, look) { look.text(at(x0)) to look.text(at(x1)) }
    val above = target != null && target.first > data.max()
    val targetText = target?.let { t -> remember(t, near, above, look) { look.text(if (near) t.second else "${t.second} ${if (above) "↑" else "↓"}") } }
    val (grow, seen) = rememberReveal(replay)
    var picked by remember(lines) { mutableStateOf<Int?>(null) }

    fun Look.px(x: Float, w: Float) = inset + (w - scale.gutter - 2 * inset) * ((x - x0) / (x1 - x0))
    val said = remember(lines) {
        val main = lines.first { it.points.isNotEmpty() }.points
        "Chart. Latest ${value(main.last().second)}. Lowest ${value(main.minOf { it.second })}, highest ${value(main.maxOf { it.second })}."
    }
    Column(modifier) {
        Canvas(
            Modifier.fillMaxWidth().height(height).then(seen).testTag("chart").semantics { contentDescription = said }
                .readable(tap, picked, { x, w -> xs.indices.minBy { abs(look.px(xs[it], w) - x) } }) { picked = it },
        ) {
            val w = size.width - scale.gutter
            // A goal that's off the chart gets a line of its own, clear of the data.
            val hint = targetText?.takeIf { target != null && !near }?.size?.height?.toFloat() ?: 0f
            val top = look.inset + if (above) hint else 0f
            val bottom = size.height - look.foot - if (above) 0f else hint
            fun py(y: Float) = scale.y(y, top, bottom)
            fun p(pt: Pair<Float, Float>) = Offset(look.px(pt.first, size.width), py(pt.second))

            grid(scale, look, w, top, bottom)
            drawText(ends.first, topLeft = Offset(0f, size.height - ends.first.size.height))
            drawText(ends.second, topLeft = Offset(w - ends.second.size.width, size.height - ends.second.size.height))
            band?.let {
                drawRect(BearColors.Good.copy(alpha = 0.12f), Offset(0f, py(it.high)), Size(w, py(it.low) - py(it.high)))
            }
            if (target != null && !near) targetText?.let { drawText(it, topLeft = Offset(0f, if (above) 0f else size.height - look.foot - it.size.height)) }
            target?.takeIf { near }?.let { t ->
                val y = py(t.first)
                drawLine(look.muted, Offset(0f, y), Offset(w, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
                targetText?.let { drawText(it, topLeft = Offset(0f, if (y - it.size.height < top) y + 1.dp.toPx() else y - it.size.height)) }
            }
            // The line runs in from the left; its last point lands at the end.
            val edge = grow.value * (w + look.inset)
            clipRect(right = edge) {
                lines.filter { it.points.isNotEmpty() }.forEach { l ->
                    if (l.look == LineLook.DOTS) l.points.forEach { drawCircle(l.color, 1.8.dp.toPx(), p(it)) } else {
                        val path = Path().apply { l.points.forEachIndexed { i, pt -> p(pt).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
                        if (l.look == LineLook.MAIN && band == null) {
                            val under = Path().apply { addPath(path); lineTo(p(l.points.last()).x, bottom); lineTo(p(l.points.first()).x, bottom); close() }
                            drawPath(under, Brush.verticalGradient(listOf(l.color.copy(alpha = 0.24f), Color.Transparent), top, bottom))
                        }
                        drawPath(path, l.color, style = Stroke((if (l.look == LineLook.MAIN) 2 else 1.4).toFloat().dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    l.marks.forEach { i ->
                        l.points.getOrNull(i)?.let { drawCircle(look.ground, 4.dp.toPx(), p(it)); drawCircle(l.color, 3.5.dp.toPx(), p(it), style = Stroke(1.5.dp.toPx())) }
                    }
                }
            }
            val land = ((grow.value - 0.985f) / 0.015f).coerceIn(0f, 1f)
            if (picked == null && land > 0f) lines.filter { it.look != LineLook.DOTS && it.points.isNotEmpty() }.forEach { l -> dot(p(l.points.last()), if (l.look == LineLook.MAIN) look.ink else l.color, look, land) }
            picked?.let { xs.getOrNull(it) }?.let { x ->
                val here = lines.mapNotNull { l -> l.points.lastOrNull { it.first == x }?.let { l to it } }
                val cx = look.px(x, size.width)
                drawLine(look.muted.copy(alpha = 0.6f), Offset(cx, top), Offset(cx, bottom), 1.dp.toPx())
                here.forEach { (l, pt) -> dot(p(pt), if (l.look == LineLook.MAIN) look.ink else l.color, look, 1f) }
                readOut(look, cx, w, at(x), here.map { (l, pt) -> l.name to value(pt.second) })
            }
        }
        ChartKey(lines.filter { it.name.isNotEmpty() && it.points.isNotEmpty() }.takeIf { it.size > 1 || band != null }.orEmpty(), band)
    }
}

/**
 * One bar for each of [values]. [line] is a dashed line with its name (a target, or what's usual). [soFar]: the last bar
 * is still being added to, so it's drawn lighter. [name] says what a bar is when you touch it.
 */
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    value: (Float) -> String,
    name: (Int) -> String = { labels[it] },
    line: Pair<Float, String>? = null,
    soFar: Boolean = false,
    height: Dp = 112.dp,
    replay: Any? = null,
    tap: Boolean = true,
    empty: String = "No data yet",
) {
    if (values.all { it <= 0f }) {
        FinePrint(empty, modifier.padding(vertical = 12.dp))
        return
    }
    SpanChart(values.map { if (it > 0f) 0f..it else null }, labels, modifier, { value(it.endInclusive) }, name, line, soFar, height, replay, tap, zero = true)
}

/**
 * Bars that start anywhere: bed to wake, for one. [axis] writes the numbers at the side; [flip] puts low numbers at the
 * top, as on a clock running down the page. [BarChart] is this with every bar standing on [zero].
 */
@Composable
fun SpanChart(
    spans: List<ClosedFloatingPointRange<Float>?>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    value: (ClosedFloatingPointRange<Float>) -> String,
    name: (Int) -> String = { labels[it] },
    line: Pair<Float, String>? = null,
    soFar: Boolean = false,
    height: Dp = 112.dp,
    replay: Any? = null,
    tap: Boolean = true,
    zero: Boolean = false,
    flip: Boolean = false,
    axis: ((Double) -> String)? = null,
) {
    val look = rememberLook()
    val scale = rememberScale(spans.filterNotNull().flatMap { listOf(it.start, it.endInclusive) } + listOfNotNull(line?.first), zero, flip, axis, line?.second)
    val names = remember(labels, look) { labels.map { look.text(it) } }
    val lineText = line?.let { l -> remember(l, look) { look.text(l.second) } }
    val (grow, seen) = rememberReveal(replay)
    var picked by remember(spans) { mutableStateOf<Int?>(null) }
    val said = remember(spans) { "Chart. " + spans.withIndex().filter { it.value != null }.joinToString { (i, s) -> "${name(i)} ${value(s!!)}" } + "." }
    Canvas(
        modifier.fillMaxWidth().height(height).then(seen).testTag("chart").semantics { contentDescription = said }
            .readable(tap, picked, { x, w -> (x / ((w - scale.gutter) / spans.size)).toInt().coerceIn(spans.indices) }) { picked = it },
    ) {
        val w = size.width - scale.gutter
        val bottom = size.height - look.foot
        val top = look.inset
        val slot = w / spans.size
        val bar = minOf(slot * 0.62f, 24.dp.toPx())
        fun cx(i: Int) = i * slot + slot / 2
        grid(scale, look, w, top, bottom, line?.first)
        val n = spans.size
        spans.forEachIndexed { i, s ->
            // From left to right, each a little after the one before.
            val g = FastOutSlowInEasing.transform(((grow.value * (n + 5) - i) / 6f).coerceIn(0f, 1f))
            val alpha = (if (picked != null && picked != i) 0.4f else 1f) * (if (soFar && i == n - 1) 0.6f else 1f)
            if (s == null && !zero) return@forEachIndexed
            if (s == null) { drawRect(look.track, Offset(cx(i) - bar / 2, bottom - 2.dp.toPx()), Size(bar, 2.dp.toPx())); return@forEachIndexed }
            val a = scale.y(s.start, top, bottom)
            val b = scale.y(s.endInclusive, top, bottom)
            val from = maxOf(a, b)
            val to = from + (minOf(a, b) - from) * g
            val r = CornerRadius(minOf(4.dp.toPx(), (from - to) / 2))
            val flat = if (zero) CornerRadius.Zero else r
            drawPath(Path().apply { addRoundRect(RoundRect(Rect(cx(i) - bar / 2, to, cx(i) + bar / 2, from), r, r, flat, flat)) }, BearColors.Data.copy(alpha = alpha))
        }
        line?.let { l ->
            val y = scale.y(l.first, top, bottom)
            drawLine(look.ink.copy(alpha = 0.7f), Offset(0f, y), Offset(w, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())))
            // Its name goes in the margin, so it never sits on a bar.
            lineText?.let { drawText(it, look.ink, Offset(size.width - it.size.width, (y - it.size.height / 2f).coerceIn(0f, bottom - it.size.height))) }
        }
        // As many names as fit, counted back from the last.
        val every = names.maxOf { it.size.width }.let { widest -> generateSequence(1) { it + 1 }.first { it * slot >= widest + 4.dp.toPx() || it >= n } }
        names.forEachIndexed { i, t ->
            if ((n - 1 - i) % every == 0) drawText(t, if (i == picked) look.ink else look.muted, Offset((cx(i) - t.size.width / 2f).coerceIn(0f, w - t.size.width), size.height - t.size.height))
        }
        picked?.let { i -> readOut(look, cx(i), w, name(i), listOf("" to (spans[i]?.let(value) ?: "None"))) }
    }
}

/** One dot for each pair, to see whether two things go together. */
@Composable
fun ScatterChart(points: List<Pair<Float, Float>>, modifier: Modifier = Modifier, x: (Float) -> String, y: (Float) -> String, empty: String) {
    if (points.size < 3 || points.distinctBy { it.first }.size < 2) { FinePrint(empty, modifier.padding(vertical = 8.dp)); return }
    val look = rememberLook()
    val scale = rememberScale(points.map { it.second })
    val x0 = points.minOf { it.first }
    val x1 = points.maxOf { it.first }
    val ends = remember(x0, x1, look) { look.text(x(x0)) to look.text(x(x1)) }
    val (grow, seen) = rememberReveal(null)
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    fun Look.px(v: Float, w: Float) = inset + (w - scale.gutter - 2 * inset) * ((v - x0) / (x1 - x0))
    Canvas(
        modifier.fillMaxWidth().height(150.dp).then(seen).testTag("chart").semantics { contentDescription = "Chart of ${points.size} points" }
            .readable(true, picked, { px, w -> points.indices.minBy { abs(look.px(points[it].first, w) - px) } }) { picked = it },
    ) {
        val w = size.width - scale.gutter
        val bottom = size.height - look.foot
        val top = look.inset
        grid(scale, look, w, top, bottom)
        drawText(ends.first, topLeft = Offset(0f, size.height - ends.first.size.height))
        drawText(ends.second, topLeft = Offset(w - ends.second.size.width, size.height - ends.second.size.height))
        points.forEachIndexed { i, (a, b) ->
            val on = grow.value * (w + 1) >= look.px(a, size.width)
            if (on) drawCircle(BearColors.Data.copy(alpha = if (picked == null || picked == i) 0.85f else 0.3f), 3.5.dp.toPx(), Offset(look.px(a, size.width), scale.y(b, top, bottom)))
        }
        picked?.let { points[it] }?.let { (a, b) -> readOut(look, look.px(a, size.width), w, x(a), listOf("" to y(b))) }
    }
}

/** A small line with no axes: a trend at a glance, inside a row or a small card. [from] and [to] are days, so gaps show as gaps. */
@Composable
fun Spark(points: List<Pair<Long, Double>>, from: Long, to: Long, modifier: Modifier = Modifier) {
    if (points.isEmpty()) return
    val dot = MaterialTheme.colorScheme.onSurface
    val (grow, seen) = rememberReveal(null, 450)
    Canvas(modifier.then(seen)) {
        val lo = points.minOf { it.second }
        val span = points.maxOf { it.second } - lo
        val r = 2.5.dp.toPx()
        fun at(p: Pair<Long, Double>) = Offset(
            r + (size.width - 2 * r) * ((p.first - from).toFloat() / (to - from)).coerceIn(0f, 1f),
            if (span <= 0) size.height / 2 else r + (size.height - 2 * r) * (1 - ((p.second - lo) / span).toFloat()),
        )
        clipRect(right = size.width * grow.value) {
            val path = Path().apply { points.forEachIndexed { i, p -> at(p).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) } } }
            drawPath(path, BearColors.Data, style = Stroke(1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        if (grow.value > 0.9f) drawCircle(dot, r, at(points.last()))
    }
}

/** The pulse as it's being read: just the moving line. */
@Composable
fun LiveTrace(points: List<Pair<Float, Float>>, modifier: Modifier = Modifier) = Canvas(modifier.fillMaxWidth().height(96.dp)) {
    if (points.size < 2) return@Canvas
    val x0 = points.first().first
    val w = (points.last().first - x0).takeIf { it > 0 } ?: return@Canvas
    val lo = points.minOf { it.second }
    val span = (points.maxOf { it.second } - lo).takeIf { it > 0 } ?: 1f
    val path = Path().apply {
        points.forEachIndexed { i, (x, y) ->
            val px = (x - x0) / w * size.width
            val py = 4.dp.toPx() + (size.height - 8.dp.toPx()) * (1 - (y - lo) / span)
            if (i == 0) moveTo(px, py) else lineTo(px, py)
        }
    }
    drawPath(path, BearColors.Data, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/** An arc of a [Ring]: from and to run 0..1 around it. */
data class RingArc(val from: Float, val to: Float, val color: Color)

/** Three quarters of a circle that sweeps round once. [dot]: where you are on it. What's inside goes in the middle. */
@Composable
fun Ring(arcs: List<RingArc>, size: Dp, stroke: Dp, modifier: Modifier = Modifier, track: Boolean = true, dot: Float? = null, content: @Composable () -> Unit) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val (grow, seen) = rememberReveal(null, 900)
    Box(modifier.size(size).then(seen), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val edge = maxOf(s, 6.dp.toPx())
            val box = Size(this.size.width - edge, this.size.height - edge)
            val corner = Offset(edge / 2, edge / 2)
            fun arc(c: Color, from: Float, to: Float) = drawArc(c, 135f + 270f * from, 270f * (to - from), false, corner, box, style = Stroke(s))
            if (track) arc(trackColor, 0f, 1f)
            arcs.forEach { a -> if (grow.value > a.from) arc(a.color, a.from, minOf(a.to, grow.value)) }
            if (dot != null && grow.value >= dot) {
                val t = Math.toRadians(135.0 + 270.0 * dot)
                drawCircle(ink, 3.5.dp.toPx(), Offset(this.size.width / 2 + (box.width / 2 * kotlin.math.cos(t)).toFloat(), this.size.height / 2 + (box.height / 2 * kotlin.math.sin(t)).toFloat()))
            }
        }
        content()
    }
}

/** A slim bar filling towards a goal. [pace]: a small tick where you'd be by now. [planned]: what's still coming, drawn faintly after it. */
@Composable
fun GoalBar(fraction: Float, modifier: Modifier = Modifier, pace: Float? = null, planned: Float = 0f) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val (grow, seen) = rememberReveal(null)
    Canvas(modifier.fillMaxWidth().height(12.dp).then(seen)) {
        val h = 4.dp.toPx()
        val y = (size.height - h) / 2
        val r = CornerRadius(h / 2)
        drawRoundRect(track, Offset(0f, y), Size(size.width, h), r)
        val w = size.width * fraction.coerceIn(0f, 1f) * grow.value
        val far = size.width * (fraction + planned).coerceIn(0f, 1f) * grow.value
        if (planned > 0 && far > w) drawRoundRect(BearColors.Data.copy(alpha = 0.35f), Offset(0f, y), Size(maxOf(far, h), h), r)
        if (w > 0) drawRoundRect(BearColors.Data, Offset(0f, y), Size(maxOf(w, h), h), r)
        pace?.let { drawRect(ink.copy(alpha = 0.8f), Offset(size.width * it.coerceIn(0f, 1f) - 0.75.dp.toPx(), 0f), Size(1.5.dp.toPx(), size.height)) }
    }
}

// ---------- What they share ----------

/** Colours, text and margins, worked out once per chart. */
private class Look(
    val ink: Color, val muted: Color, val faint: Color, val track: Color, val ground: Color, val raised: Color,
    val inset: Float, val foot: Float, val text: (String) -> TextLayoutResult, val rich: (AnnotatedString) -> TextLayoutResult,
)

@Composable
private fun rememberLook(): Look {
    val c = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer(24)
    val small = MaterialTheme.typography.labelSmall.copy(color = c.onSurfaceVariant)
    val density = androidx.compose.ui.platform.LocalDensity.current
    return remember(measurer, small, density) {
        with(density) {
            Look(
                c.onSurface, c.onSurfaceVariant, c.outlineVariant.copy(alpha = 0.55f), c.surfaceVariant, c.surfaceContainer, Color(0xFF2B2927),
                6.dp.toPx(), small.lineHeight.toPx() + 6.dp.toPx(), { measurer.measure(it, small, maxLines = 1) }, { measurer.measure(it, small.copy(fontSize = small.fontSize * 1.1f)) },
            )
        }
    }
}

/** From numbers to heights, with the clean values to draw lines at. */
private class Scale(val lo: Float, val hi: Float, val flip: Boolean, val ticks: List<Pair<Float, TextLayoutResult>>, val gutter: Float) {
    fun y(v: Float, top: Float, bottom: Float) = ((v - lo) / (hi - lo)).let { f -> if (flip) top + (bottom - top) * f else bottom - (bottom - top) * f }
}

@Composable
private fun rememberScale(values: List<Float>, zero: Boolean = false, flip: Boolean = false, axis: ((Double) -> String)? = null, side: String? = null): Scale {
    val look = rememberLook()
    val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 8.dp.toPx() }
    return remember(values, zero, flip, side, look) {
        var lo = values.minOrNull() ?: 0f
        var hi = values.maxOrNull() ?: 1f
        if (hi - lo < 1e-3f) { lo -= 1f; hi += 1f }
        val pad = (hi - lo) * 0.08f
        lo = if (zero) 0f else lo - pad
        hi += pad
        val t = if (axis == null) ChartScale.ticks(lo.toDouble(), hi.toDouble()) else (Math.ceil(lo / 3.0).toInt()..Math.floor(hi / 3.0).toInt()).map { it * 3.0 }
        val text = t.map { it.toFloat() to look.text(axis?.invoke(it) ?: ChartScale.label(it, t)) }
        Scale(lo, hi, flip, text, maxOf(text.maxOfOrNull { it.second.size.width } ?: 0, side?.let { look.text(it).size.width } ?: 0) + gap)
    }
}

/** [taken]: a height whose name is already in the margin; a number that would touch it is left out. */
private fun DrawScope.grid(scale: Scale, look: Look, w: Float, top: Float, bottom: Float, taken: Float? = null) = scale.ticks.forEach { (v, t) ->
    val y = scale.y(v, top, bottom)
    drawLine(look.faint, Offset(0f, y), Offset(w, y), 1f)
    if (taken == null || abs(scale.y(taken, top, bottom) - y) > t.size.height) drawText(t, topLeft = Offset(size.width - t.size.width, (y - t.size.height / 2f).coerceAtLeast(0f)))
}

private fun DrawScope.dot(at: Offset, color: Color, look: Look, land: Float) {
    drawCircle(look.ground, 5.5.dp.toPx() * land, at)
    drawCircle(color, 3.5.dp.toPx() * land, at)
}

/** The number under your finger, on a small plate at the top so your thumb never covers it. */
private fun DrawScope.readOut(look: Look, cx: Float, w: Float, where: String, rows: List<Pair<String, String>>) {
    val t = look.rich(buildAnnotatedString {
        withStyle(SpanStyle(color = look.muted)) { append(where) }
        rows.forEach { (name, v) ->
            append(if (rows.size > 1) "\n" else "  ")
            withStyle(SpanStyle(color = look.ink, fontWeight = FontWeight.Medium)) { append(v) }
            if (rows.size > 1 && name.isNotEmpty()) withStyle(SpanStyle(color = look.muted)) { append("  $name") }
        }
    })
    val pw = t.size.width + 16.dp.toPx()
    val ph = t.size.height + 8.dp.toPx()
    val x = (cx - pw / 2).coerceIn(0f, maxOf(0f, w - pw))
    drawRoundRect(look.raised, Offset(x, 0f), Size(pw, ph), CornerRadius(8.dp.toPx()))
    drawText(t, topLeft = Offset(x + 8.dp.toPx(), 4.dp.toPx()))
}

@Composable
private fun ChartKey(lines: List<ChartLine>, band: ChartBand?) {
    if (lines.isEmpty() && band == null) return
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        lines.forEach { l ->
            KeyItem(l.name) {
                if (l.look == LineLook.DOTS) drawCircle(l.color, 2.dp.toPx())
                else drawLine(l.color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), StrokeCap.Round)
            }
        }
        band?.let { KeyItem(it.name) { drawRoundRect(BearColors.Good.copy(alpha = 0.3f), cornerRadius = CornerRadius(2.dp.toPx())) } }
    }
}

@Composable
private fun KeyItem(name: String, mark: DrawScope.() -> Unit) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Canvas(Modifier.size(width = 12.dp, height = 8.dp)) { mark() }
    FinePrint(name)
}

/**
 * 0 to 1 the first time it comes into view, and again (quicker) when [replay] changes. Scrolling back to it shows
 * it as it was. Straight to 1 in tests, and when the phone asks for less motion.
 */
@Composable
private fun rememberReveal(replay: Any?, ms: Int = 650): Pair<Animatable<Float, AnimationVector1D>, Modifier> {
    val key = replay.toString()
    var drawn by rememberSaveable { mutableStateOf<String?>(null) }
    val p = remember { Animatable(if (drawn == key || !Motion.lively) 1f else 0f) }
    // Lists prepare rows before you reach them, so it waits until it's really on the page.
    var placed by remember { mutableStateOf(false) }
    // Not restarted by [placed]: that cut the drawing off at nothing when the page was laid out first.
    LaunchedEffect(key) {
        if (drawn != key) {
            snapshotFlow { placed }.first { it }
            val first = drawn == null
            drawn = key
            if (Motion.lively) {
                p.snapTo(0f)
                p.animateTo(1f, tween(if (first) ms else 350, easing = FastOutSlowInEasing))
            }
        }
        // However it got here, it ends up drawn.
        p.snapTo(1f)
    }
    return p to Modifier.onPlaced { placed = true }
}

/**
 * Reading a chart by touch: a tap, or sliding sideways (up and down still scrolls the page). [index] finds what's
 * nearest, with a light tick each time it changes. It stays a moment after you let go.
 */
@Composable
private fun Modifier.readable(tap: Boolean, picked: Int?, index: (x: Float, width: Float) -> Int, onPick: (Int?) -> Unit): Modifier {
    val haptics = LocalHapticFeedback.current
    val find by rememberUpdatedState(index)
    val pick by rememberUpdatedState(onPick)
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(picked, held) { if (picked != null && !held) { delay(2_500); pick(null) } }
    return pointerInput(tap) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var last = -1
            fun read(x: Float) {
                val i = find(x, size.width.toFloat())
                if (i != last) { if (last >= 0) haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick); last = i; pick(i) }
            }
            val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
            if (drag != null) {
                held = true
                read(drag.position.x)
                horizontalDrag(drag.id) { it.consume(); read(it.position.x) }
                held = false
            } else if (tap && currentEvent.changes.all { !it.pressed && !it.isConsumed }) {
                currentEvent.changes.forEach { it.consume() }
                read(down.position.x)
            }
        }
    }
}
