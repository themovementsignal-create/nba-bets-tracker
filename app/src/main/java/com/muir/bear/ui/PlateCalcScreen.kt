package com.muir.bear.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Bar
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.domain.Calc
import kotlinx.coroutines.launch

@Composable
fun PlateCalcContent(initialWeight: Double?, initialBarId: Long?) {
    val dao = Graph.dao
    val bars by dao.bars().collectAsState(initial = emptyList())
    val platesSetting by dao.settingFlow(Settings.PLATES).collectAsState(initial = Settings.DEFAULT_PLATES)
    var target by remember { mutableStateOf(initialWeight?.let { Calc.fmt(it) } ?: "100") }
    var barId by remember { mutableStateOf(initialBarId) }
    val bar = bars.firstOrNull { it.id == barId } ?: bars.firstOrNull()
    val plates = Calc.parsePlates(platesSetting ?: Settings.DEFAULT_PLATES)

    Column {
        NumberField(target, { target = it }, "Target weight (kg)", Modifier.fillMaxWidth())
        Gap(8)
        ChipGroup(bars.map { it.id.toString() }, setOfNotNull(bar?.id?.toString()), { id ->
            bars.firstOrNull { it.id.toString() == id }?.let { "${it.name} ${Calc.fmt(it.weightKg)}" } ?: id
        }) { barId = it.toLongOrNull() }
        Gap(12)
        val t = Calc.parseNumber(target)
        if (t != null && bar != null) {
            val r = Calc.plates(t, bar.weightKg, plates)
            Text("Each side:", style = MaterialTheme.typography.titleMedium)
            Text(
                if (r.perSide.isEmpty()) "Just the bar" else r.perSide.joinToString("  ") { Calc.fmt(it) },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
            )
            Muted("Loaded: ${Calc.fmt(r.achieved)} kg" + if (r.remainder > 0.001) " (${Calc.fmt(r.remainder)} kg short of target)" else "")
        }
        Gap(4)
        Muted("Plates available: ${plates.joinToString(", ") { Calc.fmt(it) }}")
    }
}

@Composable
fun PlateCalcDialog(initialWeight: Double?, initialBarId: Long?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Plate calculator") },
        text = { PlateCalcContent(initialWeight, initialBarId) },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
fun PlateCalcScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val bars by dao.bars().collectAsState(initial = emptyList())
    val platesSetting by dao.settingFlow(Settings.PLATES).collectAsState(initial = null)
    var platesText by remember(platesSetting) { mutableStateOf(platesSetting ?: Settings.DEFAULT_PLATES) }
    var newBarName by remember { mutableStateOf("") }
    var newBarKg by remember { mutableStateOf("") }

    LogScaffold("Plate calculator", nav) {
        item { SectionCard { PlateCalcContent(null, null) } }
        item {
            SectionCard("Bars") {
                bars.forEach { b ->
                    var kg by remember(b.id) { mutableStateOf(Calc.fmt(b.weightKg)) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.name, Modifier.weight(1f))
                        NumberField(kg, {
                            kg = it
                            Calc.parseNumber(it)?.let { w -> scope.launch { dao.updateBar(b.copy(weightKg = w)) } }
                        }, "kg", Modifier.width(96.dp))
                        TextButton(onClick = { scope.launch { dao.deleteBar(b.id) } }) { Text("✕", color = MaterialTheme.colorScheme.error) }
                    }
                }
                Gap(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(newBarName, { newBarName = it }, label = { Text("New bar") }, singleLine = true, modifier = Modifier.weight(1f))
                    HGap(4)
                    NumberField(newBarKg, { newBarKg = it }, "kg", Modifier.width(80.dp))
                }
                TextButton(enabled = newBarName.isNotBlank() && Calc.parseNumber(newBarKg) != null, onClick = {
                    scope.launch { dao.insertBar(Bar(name = newBarName.trim(), weightKg = Calc.parseNumber(newBarKg)!!)); newBarName = ""; newBarKg = "" }
                }) { Text("+ Add bar") }
            }
        }
        item {
            SectionCard("Plates you have (kg, comma separated)") {
                TextInput(platesText, {
                    platesText = it
                    scope.launch { dao.putSetting(Setting(Settings.PLATES, it)) }
                }, "Plates")
            }
        }
    }
}

// ---------- About ----------
