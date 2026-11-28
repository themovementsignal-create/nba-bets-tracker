@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import com.muir.bear.data.Prefs
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import com.muir.bear.Graph
import com.muir.bear.data.Activity
import com.muir.bear.data.DailySteps
import com.muir.bear.data.SessionType
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.domain.NeatSteps
import com.muir.bear.steps.Steps
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun NeatScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val activities by dao.activities().collectAsState(initial = emptyList())
    val timerStart by dao.settingFlow(Settings.NEAT_TIMER_START).collectAsState(initial = null)
    var manual by remember { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(timerStart) { while (timerStart != null) { now = System.currentTimeMillis(); delay(1000) } }

    val neat = activities.filter { it.type == SessionType.NEAT }
    val week = neat.filter { it.startedAt >= weekStartMillis() }
    val sessionsTarget = Prefs.NEAT_WEEKLY_SESSIONS.state()
    val minTarget = Prefs.NEAT_SESSION_MIN.state()
    val start = timerStart?.toLongOrNull()

    val steps by dao.dailySteps().collectAsState(initial = emptyList())
    val context = LocalContext.current
    val perMin = Prefs.NEAT_STEPS_PER_MIN.state()
    var addSteps by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    val neatToday = neat.filter { it.startedAt.toLocalDate().toEpochDay() == today() }.sumOf { it.steps }

    LogScaffold("NEAT · treadmill", nav) {
        item { StepsCard(Steps.withNeat(steps, activities), Steps.available(context), neatToday) }
        item {
            SectionCard("This week") {
                Text("${week.size} of $sessionsTarget–${sessionsTarget + 1} sessions · ${week.sumOf { it.durationMin }} min",
                    style = MaterialTheme.typography.titleLarge)
                Gap(6)
                LinearProgressIndicator(progress = { (week.size.toFloat() / sessionsTarget).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                Gap(4)
                Muted("Target: $sessionsTarget–${sessionsTarget + 1} sessions × $minTarget min")
            }
        }
        item {
            SectionCard("Treadmill timer") {
                if (start != null) {
                    Text(fmtClock((now - start) / 1000), style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                    Gap(8)
                    Muted("About %,d steps so far at your pace".format(NeatSteps.estimate(((now - start) / 60_000).toInt(), perMin)))
                    Gap(8)
                    BigButton("Stop & save", enabled = !saving, onClick = {
                        saving = true
                        scope.launch {
                            val min = ((System.currentTimeMillis() - start) / 60_000).toInt().coerceAtLeast(1)
                            // What the phone itself counted during the walk (if it was on you), so only the rest is added.
                            Steps.sampleNow(context)
                            val before = dao.setting(Settings.NEAT_TIMER_STEPS0)?.toIntOrNull()
                            val sameDay = start.toLocalDate().toEpochDay() == today()
                            val counted = if (before != null && sameDay) (dao.stepsOn(today())?.steps ?: 0) - before else null
                            val credit = NeatSteps.credit(min, perMin, counted)
                            val id = dao.insertActivity(Activity(type = SessionType.NEAT, startedAt = start, durationMin = min, steps = credit))
                            Actions.recordGearUsage(SessionType.NEAT, id, start)
                            dao.deleteSetting(Settings.NEAT_TIMER_START)
                            dao.deleteSetting(Settings.NEAT_TIMER_STEPS0)
                            saving = false
                        }
                    })
                    DangerTextButton("Cancel timer") { scope.launch { dao.deleteSetting(Settings.NEAT_TIMER_START); dao.deleteSetting(Settings.NEAT_TIMER_STEPS0) } }
                } else {
                    BigButton("Start timer", onClick = {
                        scope.launch {
                            dao.putSetting(Setting(Settings.NEAT_TIMER_START, System.currentTimeMillis().toString()))
                            Steps.sampleNow(context)
                            dao.putSetting(Setting(Settings.NEAT_TIMER_STEPS0, (dao.stepsOn(today())?.steps ?: 0).toString()))
                        }
                    })
                    Muted("Keeps running if you close the app.")
                    HowItWorks { Muted("When you stop, the steps your phone didn't count (on the treadmill console, for example) are estimated from your pace and added to today.") }
                }
            }
        }
        item {
            SectionCard("Manual entry") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NumberField(manual, { manual = it }, "Minutes", Modifier.weight(1f), decimal = false)
                    HGap()
                    Button(onClick = {
                        focus.clearFocus()
                        val min = manual.toIntOrNull() ?: return@Button
                        scope.launch {
                            val at = System.currentTimeMillis() - min * 60_000L
                            val credit = if (addSteps) NeatSteps.credit(min, perMin, null) else 0
                            val id = dao.insertActivity(Activity(type = SessionType.NEAT, startedAt = at, durationMin = min, steps = credit))
                            Actions.recordGearUsage(SessionType.NEAT, id, at)
                            manual = ""
                        }
                    }) { Text("Add") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Add estimated steps")
                        Muted("On if your phone wasn't on you, so it didn't count them.")
                    }
                    Switch(checked = addSteps, onCheckedChange = { addSteps = it })
                }
            }
        }
        item {
            SectionCard("Your walking pace") {
                Stepper("Steps a minute", perMin, { v -> scope.launch { dao.putSetting(Setting(Settings.NEAT_STEPS_PER_MIN, v.toString())) } }, step = 5, range = 60..160)
                Muted("About ${NeatSteps.kmh(perMin)} km/h. Used to estimate steps for treadmill walks. To check yours, count steps for 30 seconds and double it.")
            }
        }
        items(neat, key = { it.id }) { a ->
            DeletableRow("${a.durationMin} min" + if (a.steps > 0) " · +%,d steps".format(a.steps) else "", fmtDateTime(a.startedAt)) {
                scope.launch { dao.deleteActivity(a.id); dao.deleteGearUsageForSession(SessionType.NEAT, a.id) }
            }
        }
    }
}

// ---------- Conditioning ----------

@Composable
fun StepsCard(steps: List<DailySteps>, sensor: Boolean, neatToday: Int = 0) {
    SectionCard("Steps") {
        val today = steps.firstOrNull { it.day == today() }?.steps ?: 0
        Text("%,d today".format(today), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        if (neatToday > 0) Muted("Includes %,d estimated from treadmill walks".format(neatToday))
        val days = (6 downTo 0).map { today() - it }
        val values = days.map { d -> (steps.firstOrNull { it.day == d }?.steps ?: 0).toFloat() }
        Muted("7-day average: %,d".format(values.average().toInt()))
        Gap(6)
        BarChart(values, days.map { LocalDate.ofEpochDay(it).dayOfWeek.name.take(2).lowercase().replaceFirstChar { c -> c.uppercase() } }, values.map { false })
        if (!sensor) Muted("This phone has no step counter.")
        else Muted("Counted by your phone while you carry it (needs the Physical activity permission).")
    }
}
