@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.muir.bear.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.muir.bear.Graph
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.data.Supplement
import com.muir.bear.data.SupplementLog
import com.muir.bear.domain.SuppReminders
import com.muir.bear.reminders.SupplementReminders
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.launch

@Composable
fun SupplementsScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val supplements by dao.supplements().collectAsState(initial = emptyList())
    val log by dao.supplementLog(today()).collectAsState(initial = emptyList())
    val remindersSaved by dao.settingFlow(Settings.SUPP_REMINDERS).collectAsState(initial = null)
    val onceSaved by dao.settingFlow(Settings.SUPP_REMIND_ONCE).collectAsState(initial = null)
    val reminders = SuppReminders.parse(remindersSaved)
    val once = onceSaved?.toLongOrNull()?.takeIf { it > System.currentTimeMillis() }
    val taken = log.map { it.supplementId }.toSet()
    var edit by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var pickFor by remember { mutableStateOf<Supplement?>(null) }
    var pickAll by remember { mutableStateOf(false) }

    fun saveReminder(id: Long, minute: Int?) {
        Graph.scope.launch {
            dao.putSetting(Setting(Settings.SUPP_REMINDERS, SuppReminders.serialize(SuppReminders.set(reminders, id, minute))))
            SupplementReminders.reschedule(context)
        }
    }

    pickFor?.let { s ->
        ReminderTimeDialog(
            name = s.name,
            current = SuppReminders.timeOf(reminders, s.id),
            onDismiss = { pickFor = null },
            onPick = { minute -> pickFor = null; saveReminder(s.id, minute) },
        )
    }

    // One time for all of them (each supplement can still have its own below).
    val times = supplements.map { SuppReminders.timeOf(reminders, it.id) }
    val shared = times.firstOrNull()?.takeIf { t -> times.all { it == t } }
    fun saveAll(minute: Int?) {
        Graph.scope.launch {
            val list = supplements.fold(reminders) { acc, s -> SuppReminders.set(acc, s.id, minute) }
            dao.putSetting(Setting(Settings.SUPP_REMINDERS, SuppReminders.serialize(list)))
            SupplementReminders.reschedule(context)
        }
    }
    if (pickAll) ReminderTimeDialog(
        name = "your supplements",
        current = shared,
        onDismiss = { pickAll = false },
        onPick = { minute -> pickAll = false; saveAll(minute) },
    )

    LogScaffold("Supplements", nav) {
        item { Muted("Today: ${taken.size} of ${supplements.size} taken") }
        if (supplements.isNotEmpty()) item {
            SectionCard("Daily reminder", onClick = { pickAll = true }) {
                when {
                    shared != null -> Text("Every day at ${SuppReminders.fmt(shared)}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    times.any { it != null } -> Muted("Set per supplement below. Tap to use one time for all of them.")
                    else -> Muted("Tap to pick a time. Bear reminds you each day, listing only what you haven't ticked.")
                }
            }
        }
        items(supplements, key = { it.id }) { s ->
            SectionCard(onClick = {
                scope.launch {
                    val l = SupplementLog(s.id, today())
                    if (s.id in taken) dao.deleteSupplementLog(l) else dao.insertSupplementLog(l)
                }
            }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = s.id in taken, onCheckedChange = null)
                    HGap(12)
                    Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (edit) DangerTextButton("Remove") { scope.launch { dao.updateSupplement(s.copy(active = false)) } }
                    else TextButton(onClick = { pickFor = s }) {
                        Text(SuppReminders.timeOf(reminders, s.id)?.let { "⏰ " + SuppReminders.fmt(it) } ?: "Remind")
                    }
                }
            }
        }
        item {
            SectionCard("Remind me later") {
                if (once != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Reminder at ${fmtTime(once)}", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                        TextButton(onClick = { Graph.scope.launch { SupplementReminders.remindIn(context, null) } }) { Text("Cancel") }
                    }
                    Gap(4)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15 to "15 min", 30 to "30 min", 60 to "1 h", 120 to "2 h").forEach { (min, label) ->
                        OutlinedButton(
                            onClick = { Graph.scope.launch { SupplementReminders.remindIn(context, min) } },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) { Text(label, maxLines = 1) }
                    }
                }
                Gap(4)
                Muted("Tap Remind next to a supplement for a daily reminder. Reminders only list what you haven't ticked yet.")
                if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
                    Gap(4)
                    Text("Notifications are off for Bear, so reminders can't show. Turn them on in the phone's Settings › Apps › Bear.", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item {
            TextButton(onClick = { edit = !edit }) { Text(if (edit) "Done editing" else "Edit list") }
            if (edit) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(newName, { newName = it }, label = { Text("New supplement") }, singleLine = true, modifier = Modifier.weight(1f))
                    HGap()
                    Button(enabled = newName.isNotBlank(), onClick = {
                        focus.clearFocus()
                        scope.launch { dao.insertSupplement(Supplement(name = newName.trim(), sortOrder = supplements.size)); newName = "" }
                    }) { Text("Add") }
                }
            }
        }
    }
}

/** Daily reminder time for one supplement, or none. */
@Composable
private fun ReminderTimeDialog(name: String, current: Int?, onDismiss: () -> Unit, onPick: (Int?) -> Unit) {
    val start = current ?: 8 * 60
    val state = androidx.compose.material3.rememberTimePickerState(initialHour = start / 60, initialMinute = start % 60, is24Hour = true)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remind me about $name") },
        text = { androidx.compose.material3.TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("Every day") } },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = { onPick(null) }) { Text("No reminder") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
