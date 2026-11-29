package com.muir.bear.ui

import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import com.muir.bear.data.Prefs
import com.muir.bear.data.Pref
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.muir.bear.Graph
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.domain.Calc
import com.muir.bear.domain.ProgramReview
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(nav: Nav) {
    LogScaffold("Targets & settings", nav) {
        item {
            SettingsGroup("Body") {
                SettingRow("Bodyweight target", Prefs.BODYWEIGHT_TARGET, "kg")
                SettingRow("Protein, minimum", Prefs.PROTEIN_MIN, "g a day")
                SettingRow("Protein, maximum", Prefs.PROTEIN_MAX, "g a day")
            }
        }
        item {
            SettingsGroup("Training") {
                SettingRow("Sessions a month", Prefs.MONTHLY_SESSION_TARGET, "")
                SettingRow("NEAT sessions a week", Prefs.NEAT_WEEKLY_SESSIONS, "minimum")
                SettingRow("NEAT session length", Prefs.NEAT_SESSION_MIN, "min")
                SettingRow("Review program every", Prefs.PROGRAM_REVIEW_WEEKS, "weeks", ProgramReview.DEFAULT_WEEKS.toString())
                ProgramBlockRow()
            }
        }
        item {
            SettingsGroup("Recovery") {
                SettingRow("Sleep need", Prefs.SLEEP_NEED, "h a night")
                LinkRow("Fuel", "Rules, snack prompt, phase") { nav.go(Screen.FuelSettings) }
            }
        }
        item { Muted("Units are fixed: kg, km/m, °C.", Modifier.padding(horizontal = 4.dp)) }
    }
}

/** A titled group of settings rows on one card, divided by hairlines. */
@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    SectionCard(title) { Column { content() } }
}

/**
 * One setting: label on the left, value and unit on the right. Tap to change it in a small
 * dialog (so nothing is edited by accident while scrolling).
 */
@Composable
private fun SettingRow(label: String, pref: Pref<*>, unit: String, default: String = pref.defaultText) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val stored by dao.settingFlow(pref.key).collectAsState(initial = null)
    val shown = stored?.takeIf { it.isNotBlank() } ?: default
    var editing by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { editing = true }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f))
        Text(shown, fontWeight = FontWeight.SemiBold)
        if (unit.isNotEmpty()) { HGap(4); Muted(unit) }
    }
    if (editing) {
        var text by remember { mutableStateOf(shown) }
        val valid = Calc.parseNumber(text) != null
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(label) },
            text = { NumberField(text, { text = it }, unit.ifEmpty { label }, Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(enabled = valid, onClick = {
                    editing = false
                    scope.launch { dao.putSetting(Setting(pref.key, text.trim())) }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun LinkRow(label: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) { Text(label); Muted(detail) }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Shows how long the current training block has been running, and lets you restart the count. */
@Composable
private fun ProgramBlockRow() {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val start = Prefs.PROGRAM_START.state()
    val weeks = Prefs.PROGRAM_REVIEW_WEEKS.state()
    val workouts by dao.workoutSummaries().collectAsState(initial = emptyList())
    val status = ProgramReview.status(start, workouts.lastOrNull()?.workout?.startedAt?.toLocalDate()?.toEpochDay(), today(), weeks, null)
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Current block")
            Muted(status?.let { "Since ${fmtDay(it.startDay)} · week ${it.weeksDone + 1} of ${it.reviewWeeks}" } ?: "Starts with your first workout")
        }
        TextButton(onClick = {
            scope.launch {
                dao.putSetting(Setting(Settings.PROGRAM_START, today().toString()))
                dao.putSetting(Setting(Settings.PROGRAM_REVIEW_SNOOZE, ""))
            }
        }) { Text("Start new block") }
    }
}
