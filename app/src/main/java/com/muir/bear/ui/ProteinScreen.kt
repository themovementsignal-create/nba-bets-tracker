@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.Prefs
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.ProteinEntry
import com.muir.bear.data.ProteinPreset
import kotlinx.coroutines.launch

@Composable
fun ProteinScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val entries by dao.proteins().collectAsState(initial = emptyList())
    val presets by dao.proteinPresets().collectAsState(initial = emptyList())
    val min = Prefs.PROTEIN_MIN.state()
    val max = Prefs.PROTEIN_MAX.state()
    val todays = entries.filter { it.day == today() }
    val total = todays.sumOf { it.grams }
    var custom by remember { mutableStateOf("") }
    var editPresets by remember { mutableStateOf(false) }
    var newLabel by remember { mutableStateOf("") }
    var newGrams by remember { mutableStateOf("") }

    fun add(grams: Int, label: String) {
        scope.launch { dao.insertProtein(ProteinEntry(day = today(), at = System.currentTimeMillis(), grams = grams, label = label)) }
    }

    LogScaffold("Protein", nav) {
        item {
            SectionCard {
                Text("$total g", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                Muted(if (total >= min) "Target hit ($min–$max g) ✓" else "${min - total} g to go (target $min–$max g)")
                Gap(6)
                LinearProgressIndicator(progress = { (total.toFloat() / min).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            SectionCard("Quick add") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { p ->
                        Button(onClick = { add(p.grams, p.label) }) { Text("${p.label} · ${p.grams}g") }
                    }
                }
                Gap(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberField(custom, { custom = it }, "Grams", Modifier.weight(1f), decimal = false)
                    HGap()
                    OutlinedButton(onClick = { focus.clearFocus(); custom.toIntOrNull()?.let { add(it, "") }; custom = "" }, modifier = Modifier.height(56.dp)) { Text("Add") }
                }
                TextButton(onClick = { editPresets = !editPresets }) { Text(if (editPresets) "Done editing presets" else "Edit presets") }
                if (editPresets) {
                    presets.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${p.label} · ${p.grams}g", Modifier.weight(1f))
                            DangerTextButton("Remove") { scope.launch { dao.deleteProteinPreset(p.id) } }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.OutlinedTextField(newLabel, { newLabel = it }, label = { Text("Label") }, singleLine = true, modifier = Modifier.weight(1f))
                        HGap(4)
                        NumberField(newGrams, { newGrams = it }, "g", Modifier.width(80.dp), decimal = false)
                    }
                    TextButton(enabled = newLabel.isNotBlank() && newGrams.toIntOrNull() != null, onClick = {
                        focus.clearFocus()
                        scope.launch {
                            dao.insertProteinPreset(ProteinPreset(label = newLabel.trim(), grams = newGrams.toInt(), sortOrder = presets.size))
                            newLabel = ""; newGrams = ""
                        }
                    }) { Text("+ Add preset") }
                }
            }
        }
        item {
            val last7 = (0L..6L).map { today() - it }
            val hit = last7.count { d -> entries.filter { it.day == d }.sumOf { it.grams } >= min }
            Muted("Last 7 days: target hit on $hit of 7 days")
        }
        items(todays, key = { it.id }) { e ->
            DeletableRow("${e.grams} g" + if (e.label.isNotBlank()) " · ${e.label}" else "", fmtTime(e.at)) {
                scope.launch { dao.deleteProtein(e.id) }
            }
        }
    }
}

// ---------- Supplements ----------
