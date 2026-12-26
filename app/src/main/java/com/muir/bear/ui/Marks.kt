package com.muir.bear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// Small drawn marks. Good news on the workout page is one of these, never words.

/** [stroke] in the drawing's own units (24 across); null fills the shape. */
@Composable
private fun Mark(path: String, size: Dp, color: Color, label: String?, stroke: Float?, modifier: Modifier = Modifier) {
    val shape = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size).then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)) {
        scale(this.size.width / 24f, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(shape, color, style = if (stroke == null) Fill else Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/** A record. */
@Composable
fun Trophy(size: Dp = 14.dp, color: Color = MaterialTheme.colorScheme.primary) = Mark(
    "M8 4h8v5a4 4 0 0 1 -8 0zM8 5.5H4.8A3.2 3.2 0 0 0 8 10M16 5.5h3.2A3.2 3.2 0 0 1 16 10M12 13v4M8.5 20h7M10.5 17h3",
    size, color, "Record", 1.6f,
)

/** Better than last time ([up]), or a suggestion to go lighter. */
@Composable
fun SmallArrow(up: Boolean = true, label: String = if (up) "Up" else "Down", color: Color = MaterialTheme.colorScheme.primary) =
    Mark(if (up) "M12 3L22 20H2z" else "M12 21L2 4H22z", 6.dp, color, label, null)

@Composable
internal fun TickMark(color: Color) = Mark("M5.5 12.5l4.5 4.5 8.5 -10", 24.dp, color, null, 2.2f)

/** On a timed set: tapping starts its countdown. */
@Composable
internal fun PlayMark(color: Color) = Mark("M8 5v14l11 -7z", 20.dp, color, null, null)

@Composable
internal fun DragMark(color: Color) = Mark("M3 6h18M3 12h18M3 18h18", 14.dp, color, null, 2.2f)
