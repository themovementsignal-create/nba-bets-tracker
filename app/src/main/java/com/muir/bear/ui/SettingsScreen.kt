package com.muir.bear.ui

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
        item { SettingField("Bodyweight target (kg)", Prefs.BODYWEIGHT_TARGET) }
        item { SettingField("Protein target minimum (g/day)", Prefs.PROTEIN_MIN) }
        item { SettingField("Protein target maximum (g/day)", Prefs.PROTEIN_MAX) }
        item { SettingField("Training sessions per month target", Prefs.MONTHLY_SESSION_TARGET) }
        item { SettingField("NEAT sessions per week (minimum)", Prefs.NEAT_WEEKLY_SESSIONS) }
        item { SettingField("NEAT session length (min)", Prefs.NEAT_SESSION_MIN) }
        item { SettingField("Sleep need (hours a night)", Prefs.SLEEP_NEED) }
        item { SettingField("Review program every (weeks)", Prefs.PROGRAM_REVIEW_WEEKS, ProgramReview.DEFAULT_WEEKS.toString()) }
        item { ProgramBlockRow() }
        item {
            TextButton(onClick = { nav.go(Screen.FuelSettings) }, modifier = Modifier.fillMaxWidth()) {
                Text("Fuel: rules, snack prompt, phase", Modifier.weight(1f))
                Text("›")
            }
        }
        item { Muted("Units are fixed: kg, km/m, °C.") }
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
    Row(verticalAlignment = Alignment.CenterVertically) {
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

@Composable
private fun SettingField(label: String, pref: Pref<*>, default: String = pref.defaultText) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val value by dao.settingFlow(pref.key).collectAsState(initial = null)
    var text by remember(value) { mutableStateOf(value ?: default) }
    NumberField(text, {
        text = it
        if (Calc.parseNumber(it) != null) scope.launch { dao.putSetting(Setting(pref.key, it)) }
    }, label, Modifier.fillMaxWidth())
}

// ---------- Venues ----------
