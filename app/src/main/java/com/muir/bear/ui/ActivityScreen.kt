@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Activity
import com.muir.bear.data.ConditioningKind
import com.muir.bear.data.SessionType
import com.muir.bear.domain.Calc
import com.muir.bear.domain.Stairs
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun ActivityScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val activities by dao.activities().collectAsState(initial = emptyList())
    var kind by remember { mutableStateOf(ConditioningKind.all.first()) }
    var kindMenu by remember { mutableStateOf(false) }
    var duration by remember { mutableStateOf("30") }
    var floors by remember { mutableStateOf("") }
    var rpe by remember { mutableStateOf<Int?>(null) }
    var notes by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val list = activities.filter { it.type == SessionType.BASKETBALL || it.type == SessionType.CONDITIONING }
    val stairs = list.filter { it.kind == Stairs.KIND }
    val isStairs = kind == Stairs.KIND

    LogScaffold("Conditioning", nav) {
        if (stairs.any { it.floors > 0 }) item {
            val weekStart = Calc.mondayOf(LocalDate.now()).toEpochDay()
            val sum = Stairs.summary(stairs.map { Stairs.Session(it.startedAt.toLocalDate().toEpochDay(), it.floors, it.durationMin) }, weekStart)
            SectionCard("Stairmaster") {
                Text(
                    "%,d floors this week".format(sum.weekFloors),
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold,
                )
                Muted(
                    "About %,d m climbed in %d %s.".format(Stairs.metres(sum.weekFloors), sum.weekSessions, if (sum.weekSessions == 1) "session" else "sessions"),
                )
                Gap(4)
                Muted("Best session: ${Stairs.label(sum.bestFloors)}" + (sum.bestPerMin?.let { " · best pace $it floors/min" } ?: ""))
            }
        }
        item {
            SectionCard("New session") {
                Text("What did you do?")
                Gap(4)
                Box {
                    OutlinedButton(onClick = { kindMenu = true }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                        Text(kind, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Text("▾")
                    }
                    DropdownMenu(expanded = kindMenu, onDismissRequest = { kindMenu = false }) {
                        ConditioningKind.all.forEach { k ->
                            DropdownMenuItem(text = { Text(k) }, onClick = { kind = k; kindMenu = false; saved = false })
                        }
                    }
                }
                Gap(8)
                NumberField(duration, { duration = it }, "Duration (minutes)", Modifier.fillMaxWidth(), decimal = false)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (if (isStairs) listOf(10, 15, 20, 30, 45) else listOf(30, 45, 60, 90, 120))
                        .forEach { m -> AssistChip(onClick = { duration = "$m" }, label = { Text("$m") }) }
                }
                if (isStairs) {
                    Gap(8)
                    NumberField(floors, { floors = it; saved = false }, "Floors climbed (from the console)", Modifier.fillMaxWidth(), decimal = false)
                    val f = floors.toIntOrNull() ?: 0
                    if (f > 0) {
                        val pace = Stairs.perMin(f, duration.toIntOrNull() ?: 0)
                        Muted("About %,d steps · %,d m up".format(Stairs.steps(f), Stairs.metres(f)) + (pace?.let { " · $it floors/min" } ?: ""))
                    } else Muted("Optional. One floor is 16 steps, about 3 m.")
                }
                Gap(8)
                Text("Session RPE (1 = very easy, 10 = maximal)")
                Gap(4)
                RatingRow(rpe, { rpe = it }, 1..5)
                Gap(4)
                RatingRow(rpe, { rpe = it }, 6..10)
                Gap(8)
                TextInput(notes, { notes = it }, "Notes (optional)")
                Gap(8)
                val min = duration.toIntOrNull()
                BigButton(if (saved) "Saved ✓" else "Save", enabled = min != null && min > 0 && rpe != null, onClick = {
                    focus.clearFocus()
                    scope.launch {
                        val m = min ?: return@launch
                        val at = System.currentTimeMillis() - m * 60_000L
                        val fl = if (isStairs) (floors.toIntOrNull() ?: 0).coerceAtLeast(0) else 0
                        val id = dao.insertActivity(Activity(type = SessionType.CONDITIONING, startedAt = at, durationMin = m, rpe = rpe, notes = notes, kind = kind, floors = fl))
                        Actions.recordGearUsage(SessionType.CONDITIONING, id, at)
                        notes = ""; rpe = null; floors = ""; saved = true
                    }
                })
                if (rpe != null && min != null) Muted("Load: ${rpe!! * min} (RPE × minutes)")
            }
        }
        items(list, key = { it.id }) { a ->
            DeletableRow(
                activityTitle(a) + " · ${a.durationMin} min" + (if (a.floors > 0) " · ${Stairs.label(a.floors)}" else "") + (a.rpe?.let { " · RPE $it · load ${it * a.durationMin}" } ?: ""),
                fmtDateTime(a.startedAt) + if (a.notes.isNotBlank()) " · ${a.notes}" else "",
            ) { scope.launch { dao.deleteActivity(a.id); dao.deleteGearUsageForSession(a.type, a.id) } }
        }
    }
}

/** "Conditioning · Rower", or "Basketball" for older entries. */
fun activityTitle(a: Activity): String =
    if (a.type == SessionType.CONDITIONING && a.kind.isNotBlank()) "Conditioning · ${a.kind}" else SessionType.label(a.type)

// ---------- Morning check-in ----------
