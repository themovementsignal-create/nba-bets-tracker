package com.muir.bear.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Button
import androidx.compose.material3.Switch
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
import com.muir.bear.data.Equipment
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.data.Venue
import com.muir.bear.domain.Calc
import kotlinx.coroutines.launch

@Composable
fun VenuesScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val venues by dao.venues().collectAsState(initial = emptyList())
    val activeId by dao.settingFlow(Settings.ACTIVE_VENUE).collectAsState(initial = null)
    var newName by remember { mutableStateOf("") }

    LogScaffold("Gyms & travel mode", nav) {
        item {
            Muted("Pick where you're training on the Train tab.")
            HowItWorks { Muted("When a template exercise needs equipment the gym doesn't have, its first suitable alternative is used instead. Mark a gym as travel to label those workouts.") }
        }
        venues.forEach { v ->
            item(key = v.id) {
                SectionCard(v.name + if (v.id.toString() == activeId) " (active)" else "") {
                    ChipGroup(Equipment.all, Calc.tags(v.equipment), Equipment::label) { tag ->
                        val tags = Calc.tags(v.equipment)
                        val updated = if (tag in tags) tags - tag else tags + tag
                        scope.launch { dao.updateVenue(v.copy(equipment = updated.joinToString(","))) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Travel / hotel gym", Modifier.weight(1f))
                        Switch(checked = v.isTravel, onCheckedChange = { scope.launch { dao.updateVenue(v.copy(isTravel = it)) } })
                    }
                    Row {
                        TextButton(onClick = { scope.launch { dao.putSetting(Setting(Settings.ACTIVE_VENUE, v.id.toString())) } }) { Text("Train here") }
                        if (venues.size > 1) DangerTextButton("Delete") { scope.launch { dao.deleteVenue(v.id) } }
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.OutlinedTextField(newName, { newName = it }, label = { Text("New gym") }, singleLine = true, modifier = Modifier.weight(1f))
                HGap()
                Button(enabled = newName.isNotBlank(), onClick = {
                    scope.launch { dao.insertVenue(Venue(name = newName.trim(), equipment = "")); newName = "" }
                }) { Text("Add") }
            }
        }
    }
}
