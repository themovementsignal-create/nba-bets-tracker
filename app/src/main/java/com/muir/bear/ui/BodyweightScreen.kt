@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.Prefs
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.ui.theme.BearColors
import com.muir.bear.data.BodyWeight
import com.muir.bear.domain.Calc
import kotlinx.coroutines.launch

@Composable
fun BodyweightScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val entries by dao.bodyweights().collectAsState(initial = emptyList())
    val target = Prefs.BODYWEIGHT_TARGET.state()
    var input by remember(entries.firstOrNull()?.id) { mutableStateOf(entries.firstOrNull()?.kg?.let { Calc.fmt(it) } ?: "") }
    val points = entries.map { it.day to it.kg }
    val avg = Calc.rollingAverage(points)
    val latestAvg = avg.lastOrNull()?.second

    LogScaffold("Bodyweight", nav) {
        item {
            SectionCard("Today") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberField(input, { input = it }, "kg", Modifier.weight(1f))
                    HGap()
                    Button(onClick = {
                        focus.clearFocus()
                        val kg = Calc.parseNumber(input) ?: return@Button
                        scope.launch {
                            val existing = dao.bodyweight(today())
                            dao.upsertBodyweight(BodyWeight(id = existing?.id ?: 0, day = today(), kg = kg))
                        }
                    }, modifier = Modifier.height(56.dp)) { Text("Save") }
                }
            }
        }
        item {
            SectionCard("Trend") {
                if (latestAvg != null) {
                    StatLine("7-day average", "${Calc.fmt(latestAvg)} kg")
                    StatLine("Target", "${Calc.fmt(target)} kg")
                    StatLine("To go", "${Calc.fmt(latestAvg - target)} kg")
                    val weekAgo = avg.lastOrNull { it.first <= today() - 7 }?.second
                    if (weekAgo != null) StatLine("Change vs last week", "${if (latestAvg - weekAgo >= 0) "+" else ""}${Calc.fmt(latestAvg - weekAgo)} kg")
                    Gap(8)
                }
                val recent = points.filter { it.first >= today() - 90 }
                TrendChart(
                    listOf(
                        ChartLine(recent.map { it.first.toFloat() to it.second.toFloat() }, MaterialTheme.colorScheme.onSurfaceVariant, "Each day", LineLook.DOTS),
                        ChartLine(avg.filter { it.first >= today() - 90 }.map { it.first.toFloat() to it.second.toFloat() }, BearColors.Data, "7-day average"),
                    ),
                    value = { "${Calc.fmt(Calc.round2(it.toDouble()))} kg" }, target = target.toFloat() to "Target ${Calc.fmt(target)}",
                )
            }
        }
        items(entries, key = { it.id }) { b ->
            DeletableRow("${Calc.fmt(b.kg)} kg", fmtDay(b.day)) { scope.launch { dao.deleteBodyweight(b.id) } }
        }
    }
}
