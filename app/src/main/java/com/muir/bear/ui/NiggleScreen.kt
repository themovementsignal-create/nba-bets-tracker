@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Niggle
import kotlinx.coroutines.launch

private data class Region(val name: String, val x: Float, val y: Float, val side: String)

private val regions = listOf(
    Region("Head / neck", 0.5f, 0.07f, "Centre"),
    Region("Shoulder", 0.27f, 0.19f, "Left"), Region("Shoulder", 0.73f, 0.19f, "Right"),
    Region("Upper back / chest", 0.5f, 0.24f, "Centre"),
    Region("Elbow", 0.17f, 0.35f, "Left"), Region("Elbow", 0.83f, 0.35f, "Right"),
    Region("Lower back", 0.5f, 0.38f, "Centre"),
    Region("Wrist / hand", 0.1f, 0.49f, "Left"), Region("Wrist / hand", 0.9f, 0.49f, "Right"),
    Region("Hip", 0.36f, 0.48f, "Left"), Region("Hip", 0.64f, 0.48f, "Right"),
    Region("Groin / adductor", 0.5f, 0.53f, "Centre"),
    Region("Thigh / hamstring", 0.38f, 0.62f, "Left"), Region("Thigh / hamstring", 0.62f, 0.62f, "Right"),
    Region("Knee", 0.39f, 0.72f, "Left"), Region("Knee", 0.61f, 0.72f, "Right"),
    Region("Calf / Achilles", 0.39f, 0.83f, "Left"), Region("Calf / Achilles", 0.61f, 0.83f, "Right"),
    Region("Ankle / foot", 0.39f, 0.95f, "Left"), Region("Ankle / foot", 0.61f, 0.95f, "Right"),
)

@Composable
private fun BodyMap(selected: Region?, onSelect: (Region) -> Unit) {
    val body = MaterialTheme.colorScheme.surfaceVariant
    val dot = MaterialTheme.colorScheme.primary
    val sel = MaterialTheme.colorScheme.error
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(0.62f)) {
        val w = maxWidth
        val h = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            val W = size.width; val H = size.height
            drawCircle(body, radius = W * 0.08f, center = Offset(W * 0.5f, H * 0.07f))
            drawRoundRect(body, Offset(W * 0.32f, H * 0.14f), Size(W * 0.36f, H * 0.36f), CornerRadius(30f, 30f))
            drawRoundRect(body, Offset(W * 0.14f, H * 0.16f), Size(W * 0.14f, H * 0.36f), CornerRadius(30f, 30f))
            drawRoundRect(body, Offset(W * 0.72f, H * 0.16f), Size(W * 0.14f, H * 0.36f), CornerRadius(30f, 30f))
            drawRoundRect(body, Offset(W * 0.33f, H * 0.5f), Size(W * 0.15f, H * 0.48f), CornerRadius(30f, 30f))
            drawRoundRect(body, Offset(W * 0.52f, H * 0.5f), Size(W * 0.15f, H * 0.48f), CornerRadius(30f, 30f))
        }
        regions.forEach { r ->
            val isSel = selected == r
            Box(
                Modifier
                    .offset(x = w * r.x - 18.dp, y = h * r.y - 18.dp)
                    .size(36.dp)
                    .background(if (isSel) sel else dot.copy(alpha = 0.55f), CircleShape)
                    .clickable { onSelect(r) },
            )
        }
        Text("L", Modifier.offset(x = 4.dp, y = 4.dp), style = MaterialTheme.typography.titleMedium)
        Text("R", Modifier.offset(x = w - 20.dp, y = 4.dp), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun NiggleScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val niggles by dao.niggles().collectAsState(initial = emptyList())
    var region by remember { mutableStateOf<Region?>(null) }
    var severity by remember { mutableStateOf(3f) }
    var notes by remember { mutableStateOf("") }

    LogScaffold("Niggles", nav) {
        item {
            SectionCard("Where? (mirror view: your left is on the left)") {
                BodyMap(region) { region = it }
                Gap(8)
                Text(region?.let { "${it.side} ${it.name}".removePrefix("Centre ") } ?: "Tap a dot", style = MaterialTheme.typography.titleLarge)
                if (region != null && region!!.side != "Centre") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Left", "Right", "Both").forEach { side ->
                            AssistChip(onClick = { region = region!!.copy(side = side) }, label = { Text(side) })
                        }
                    }
                }
                Gap(8)
                Text("Severity: ${severity.toInt()}/10")
                Slider(value = severity, onValueChange = { severity = it }, valueRange = 0f..10f, steps = 9)
                TextInput(notes, { notes = it }, "Notes (what aggravates it?)", singleLine = false)
                Gap(8)
                BigButton("Save", enabled = region != null, onClick = {
                    focus.clearFocus()
                    val r = region ?: return@BigButton
                    scope.launch {
                        dao.insertNiggle(Niggle(at = System.currentTimeMillis(), region = r.name, side = r.side, severity = severity.toInt(), notes = notes))
                        notes = ""; region = null
                    }
                })
            }
        }
        items(niggles, key = { it.id }) { n ->
            DeletableRow(
                "${if (n.side == "Centre") "" else n.side + " "}${n.region} · ${n.severity}/10",
                fmtDateTime(n.at) + if (n.notes.isNotBlank()) " · ${n.notes}" else "",
            ) { scope.launch { dao.deleteNiggle(n.id) } }
        }
    }
}

// ---------- Bodyweight ----------
