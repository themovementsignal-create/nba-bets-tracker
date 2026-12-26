@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.SaunaSession
import com.muir.bear.data.SessionType
import kotlinx.coroutines.launch

@Composable
fun SaunaScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val sessions by dao.saunas().collectAsState(initial = emptyList())
    var rounds by remember { mutableIntStateOf(3) }
    var minutes by remember { mutableIntStateOf(15) }
    var temp by remember { mutableIntStateOf(90) }
    var cold by remember { mutableStateOf(false) }
    var coldMin by remember { mutableIntStateOf(2) }
    var notes by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val weekMin = sessions.filter { it.at >= weekStartMillis() }.sumOf { it.rounds * it.minutesPerRound }

    LogScaffold("Sauna", nav) {
        item {
            SectionCard("New session") {
                Stepper("Rounds", rounds, { rounds = it }, range = 1..8)
                Gap(8)
                Stepper("Minutes / round", minutes, { minutes = it }, range = 1..40)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(12, 13, 14, 15).forEach { m -> AssistChip(onClick = { minutes = m }, label = { Text("$m") }) }
                }
                Gap(8)
                Stepper("Temperature", temp, { temp = it }, step = 5, range = 40..120, suffix = "°C")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(80, 85, 90, 95, 100).forEach { t -> AssistChip(onClick = { temp = t }, label = { Text("$t°") }) }
                }
                Gap(8)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Cold contrast", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Switch(checked = cold, onCheckedChange = { cold = it })
                }
                if (cold) {
                    // Tornero-Aguilera et al., 2026; Petersen & Fyfe, 2021.
                    FinePrint("Regular cold plunges straight after lifting can slow muscle growth. Other days are fine.")
                    Gap(4)
                    Stepper("Cold minutes (total)", coldMin, { coldMin = it }, range = 0..30)
                }
                Gap(8)
                TextInput(notes, { notes = it }, "Notes (optional)")
                Gap(8)
                BigButton(if (saved) "Saved ✓" else "Save ${rounds * minutes} min session", onClick = {
                    focus.clearFocus()
                    scope.launch {
                        val now = System.currentTimeMillis()
                        val id = dao.insertSauna(SaunaSession(at = now, rounds = rounds, minutesPerRound = minutes, tempC = temp, coldContrast = cold, coldMinutes = if (cold) coldMin else 0, notes = notes))
                        Actions.recordGearUsage(SessionType.SAUNA, id, now)
                        notes = ""; saved = true
                    }
                })
            }
        }
        item { Muted("This week: $weekMin min in the sauna") }
        items(sessions, key = { it.id }) { s ->
            DeletableRow(
                "${s.rounds} × ${s.minutesPerRound} min at ${s.tempC}°C" + if (s.coldContrast) " + cold ${s.coldMinutes} min" else "",
                fmtDateTime(s.at) + if (s.notes.isNotBlank()) " · ${s.notes}" else "",
            ) { scope.launch { dao.deleteSauna(s.id); dao.deleteGearUsageForSession(SessionType.SAUNA, s.id) } }
        }
    }
}
