@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalFocusManager
import com.muir.bear.Graph
import com.muir.bear.data.CheckIn
import com.muir.bear.data.Sleep
import kotlinx.coroutines.launch

@Composable
fun CheckInScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val checkIns by dao.checkIns().collectAsState(initial = emptyList())
    val todays = checkIns.firstOrNull { it.day == today() }
    var sleep by remember(todays) { mutableStateOf(todays?.sleep) }
    var soreness by remember(todays) { mutableStateOf(todays?.soreness) }
    var energy by remember(todays) { mutableStateOf(todays?.energy) }

    LogScaffold("Morning check-in", nav) {
        item {
            SectionCard("Today") {
                Text("Sleep (1 = terrible, 5 = great)"); Gap(4)
                RatingRow(sleep, { sleep = it }); Gap(12)
                Text("Soreness (1 = none, 5 = very sore)"); Gap(4)
                RatingRow(soreness, { soreness = it }); Gap(12)
                Text("Energy (1 = flat, 5 = great)"); Gap(4)
                RatingRow(energy, { energy = it }); Gap(12)
                BigButton(if (todays != null) "Update" else "Save", enabled = sleep != null && soreness != null && energy != null, onClick = {
                    scope.launch {
                        dao.upsertCheckIn(CheckIn(id = todays?.id ?: 0, day = today(), sleep = sleep!!, soreness = soreness!!, energy = energy!!))
                        nav.back()
                    }
                })
            }
        }
        items(checkIns, key = { it.id }) { c ->
            DeletableRow("Sleep ${c.sleep} · Soreness ${c.soreness} · Energy ${c.energy}", fmtDay(c.day)) {
                scope.launch { dao.deleteCheckIn(c.id) }
            }
        }
    }
}

// ---------- Niggles ----------
