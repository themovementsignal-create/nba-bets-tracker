package com.muir.bear.ui

import com.muir.bear.data.Prefs
import android.Manifest
import android.app.NotificationManager
import android.app.Activity
import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.muir.bear.Graph
import com.muir.bear.MainActivity
import com.muir.bear.data.Setting
import com.muir.bear.data.Settings
import com.muir.bear.data.Sleep
import com.muir.bear.data.put
import com.muir.bear.domain.AlarmPlan
import com.muir.bear.domain.Calc
import com.muir.bear.domain.SleepAnalysis
import com.muir.bear.domain.SleepNights
import com.muir.bear.domain.SleepSamples
import com.muir.bear.sleep.SleepTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.ln
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.media.AudioManager
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.width
import com.muir.bear.sleep.WakeAlarm

private fun fmtHours(min: Long): String = "${min / 60}h ${min % 60}m"

@Composable
fun SleepScreen(nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val live by SleepTracker.state.collectAsState()
    val justFinished by SleepTracker.justFinished.collectAsState()
    val sleeps by dao.sleeps().collectAsState(initial = emptyList())
    val alarmTime = Prefs.ALARM_TIME.state()
    val alarmOn = Prefs.ALARM_ON.state()
    val alarmDays = AlarmPlan.parseDays(Prefs.ALARM_DAYS.state())
    val window = Prefs.ALARM_WINDOW.state()
    val snoreOn = Prefs.SNORE_ON.state()
    val morningOn = Prefs.MORNING_AFTER_ALARM.state()
    val alarmSound by dao.settingFlow(Settings.ALARM_SOUND).collectAsState(initial = null)
    val ringing by WakeAlarm.ringing.collectAsState()
    val nextAlarm by WakeAlarm.next.collectAsState()
    var showManual by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    fun put(key: String, value: String) = scope.launch { dao.putSetting(Setting(key, value)) }

    /** Saves the alarm, has Android hold it, and moves tonight's if you're already tracking. */
    fun setAlarm(on: Boolean = alarmOn, time: String = alarmTime, days: Set<Int> = alarmDays) {
        scope.launch {
            dao.put(Prefs.ALARM_TIME, time)
            dao.put(Prefs.ALARM_DAYS, AlarmPlan.storeDays(days))
            dao.put(Prefs.ALARM_ON, on)
            WakeAlarm.sync(context)
            SleepTracker.setAlarm(context, AlarmPlan.tonight(WakeAlarm.nextAt(context), System.currentTimeMillis()), window)
        }
    }

    if (pickTime) AlarmTimeDialog(alarmTime, onDismiss = { pickTime = false }) { hhmm ->
        pickTime = false
        setAlarm(on = true, time = hhmm)
    }

    fun start(listen: Boolean) {
        SleepTracker.start(context, AlarmPlan.tonight(WakeAlarm.nextAt(context), System.currentTimeMillis()), window, listen)
    }

    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> start(granted) }

    LogScaffold("Sleep", nav) {
        if (ringing) item { RingingCard() }
        val l = live
        if (l != null) {
            item { TrackingCard(l, nextAlarm, onChangeAlarm = { pickTime = true }) }
        } else {
            // A tracked night that's still open with no tracker running was interrupted.
            sleeps.firstOrNull { it.tracked && it.wakeAt == null }?.let { open -> item { InterruptedCard(open) } }
            val rateId = justFinished
            val toRate = rateId?.let { id -> sleeps.firstOrNull { it.id == id && it.quality == null } }
            if (toRate != null) item {
                SectionCard("Good morning — how did you sleep?") {
                    SleepNights.asleepMin(toRate)?.let { Text("${fmtHours(it)} asleep", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary) }
                    Muted("1 = terrible, 5 = great")
                    Gap(4)
                    RatingRow(null, { q ->
                        scope.launch { dao.updateSleep(toRate.copy(quality = q)) }
                        SleepTracker.justFinished.value = null
                    })
                    TextButton(onClick = { nav.go(Screen.SleepNight(toRate.id)) }) { Text("See last night ›") }
                }
            }
            item {
                SectionCard("Wake-up alarm") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable { pickTime = true }.testTag("alarmTime")) {
                            Text(alarmTime, style = MaterialTheme.typography.displaySmall, color = if (alarmOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            AlarmStatus(alarmOn, alarmDays.isEmpty(), nextAlarm)
                        }
                        Switch(checked = alarmOn, onCheckedChange = { setAlarm(on = it) }, modifier = Modifier.testTag("alarmSwitch"))
                    }
                    if (alarmOn) {
                        TextButton(onClick = { pickTime = true }) { Text("Change time") }
                        DayPicker(alarmDays) { setAlarm(days = it) }
                        Gap(8)
                        Text("Wake-up window (minutes)")
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(0, 10, 20, 30, 45).forEach { w ->
                                val label = if (w == 0) "Exact" else "$w"
                                val pad = PaddingValues(horizontal = 4.dp)
                                if (w == window) Button(onClick = { }, Modifier.weight(1f), contentPadding = pad) { Text(label, maxLines = 1) }
                                else OutlinedButton(onClick = { put(Settings.ALARM_WINDOW, w.toString()) }, Modifier.weight(1f), contentPadding = pad) { Text(label, maxLines = 1) }
                            }
                        }
                        if (window > 0) Muted("On nights you track, it can ring from ${runCatching { LocalTime.parse(alarmTime).minusMinutes(window.toLong()).toString() }.getOrDefault("")} if you're already stirring.")
                        Gap(8)
                        AlarmSoundRow(alarmSound) { put(Settings.ALARM_SOUND, it) }
                        Gap(8)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Morning check-ins")
                                Muted("When you turn the alarm off or stop tracking, open check-in, bodyweight, supplements and HRV on one screen.")
                            }
                            Switch(checked = morningOn, onCheckedChange = { put(Settings.MORNING_AFTER_ALARM, if (it) "1" else "0") })
                        }
                    }
                    Gap(8)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Snore detection")
                            Muted("Listens with the microphone; sounds are classified on the phone and never recorded.")
                        }
                        Switch(checked = snoreOn, onCheckedChange = { put(Settings.SNORE_ON, if (it) "1" else "0") })
                    }
                    if (alarmOn) {
                        Gap(8)
                        AlarmReliabilityCard()
                    }
                    Gap(12)
                    BigButton("🌙 Start sleep tracking", onClick = {
                        if (snoreOn && ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                            micPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            start(snoreOn)
                        }
                    })
                    Gap(4)
                    Muted("Put the phone face down on the mattress near your pillow, ideally plugged in.")
                }
            }
            item {
                TextButton(onClick = { showManual = !showManual }) { Text(if (showManual) "Hide manual log" else "Forgot to track? Log a night manually") }
                if (showManual) ManualSleepCard()
            }
        }
        val nights = sleeps.filter { it.wakeAt != null }
        if (nights.isNotEmpty()) item { Text("Nights", style = MaterialTheme.typography.titleMedium) }
        nights.forEach { s -> item(key = s.id) { NightRow(s) { nav.go(Screen.SleepNight(s.id)) } } }
    }
}

@Composable
private fun TrackingCard(l: SleepTracker.Live, nextAlarm: Long?, onChangeAlarm: () -> Unit) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    SectionCard {
        Text("Tracking your sleep 🌙", style = MaterialTheme.typography.headlineSmall)
        Muted("Since ${fmtTime(l.startedAt)} · ${fmtHours((now - l.startedAt) / 60_000)}")
        if (l.resumed) Muted("Picked back up after your phone closed Bear for a while.")
        Gap(8)
        StatLine("Alarm", l.alarmAt?.let { fmtTime(it) + if (l.windowMin > 0) " (window ${l.windowMin} min)" else "" } ?: "None tonight")
        if (nextAlarm != null && l.alarmAt != null && nextAlarm != l.alarmAt) StatLine("Snoozed until", fmtTime(nextAlarm))
        TextButton(onClick = onChangeAlarm) { Text(if (l.alarmAt == null) "Set an alarm" else "Change alarm time") }
        StatLine("Snore detection", when {
            !l.listening -> "Off"
            l.modelReady -> "On · ${l.snoreSec / 60} min so far"
            else -> "Loudness only"
        })
        Gap(12)
        BigButton("Stop · I'm awake", onClick = {
            SleepTracker.stop(context)
            // Up before the alarm: same morning check-ins as "I'm up".
            MainActivity.openRequest.value = "morning"
        })
    }
}

/** Shown whenever the alarm is ringing, with or without tracking. */
@Composable
private fun RingingCard() {
    val context = LocalContext.current
    SectionCard {
        Text("Good morning ☀", style = MaterialTheme.typography.headlineSmall)
        Gap(12)
        BigButton("I'm up", onClick = {
            WakeAlarm.dismiss(context)
            MainActivity.openRequest.value = "morning"
        })
        Gap(8)
        BigButton("Snooze ${WakeAlarm.SNOOZE_MIN} min", onClick = { WakeAlarm.snooze(context) }, secondary = true)
    }
}

/** A tracked night that stopped early: say so plainly, and offer to resume or end it. */
@Composable
private fun InterruptedCard(open: Sleep) {
    val context = LocalContext.current
    val samples by Graph.dao.sleepSamplesFlow(open.id).collectAsState(initial = emptyList())
    val last = samples.maxOfOrNull { it.at }
    val nextAlarm by WakeAlarm.next.collectAsState()
    SectionCard("Tracking stopped") {
        Text(
            "Bear stopped recording at ${fmtTime(last?.plus(60_000) ?: open.bedAt)}" +
                (AlarmPlan.tonight(nextAlarm, System.currentTimeMillis())?.let { ". Your ${fmtTime(it)} alarm is still set with Android." } ?: "."),
        )
        Muted("Usually the phone's battery saver closing apps overnight. The checks under Wake-up alarm help stop it happening again.")
        Gap(8)
        BigButton("Resume tracking", onClick = { SleepTracker.resume(context) })
        Gap(8)
        BigButton("End the night", onClick = {
            Graph.scope.launch {
                SleepTracker.closeNight(open.id, (last ?: open.bedAt) + 60_000)
                SleepTracker.saveSession(context, null)
                SleepTracker.justFinished.value = open.id
            }
        }, secondary = true)
    }
}

/** What Android says it will do, not what the switch says: when the alarm next rings. */
@Composable
private fun AlarmStatus(on: Boolean, noDays: Boolean, next: Long?) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var held by remember { mutableStateOf(true) }
    LaunchedEffect(on, next) {
        while (true) {
            now = System.currentTimeMillis()
            if (next != null && next > now) {
                // Two misses in a row: give Android a moment after a change before saying so.
                val ok = WakeAlarm.held(context)
                if (!ok) delay(1_000)
                held = ok || WakeAlarm.held(context)
            }
            delay(5_000)
        }
    }
    when {
        next == null -> Muted(if (!on) "Off" else if (noDays) "No days picked, so it won't ring" else "Not set yet", Modifier.testTag("alarmStatus"))
        next <= now -> Muted("Ringing", Modifier.testTag("alarmStatus"))
        !held -> Text(
            "Android isn't holding this alarm. Check \u201cAlarms allowed\u201d below, then switch it off and on.",
            Modifier.testTag("alarmStatus"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium,
        )
        WakeAlarm.isSnoozed(context) -> Muted("Snoozed until ${fmtTime(next)}", Modifier.testTag("alarmStatus"))
        else -> Muted("Set: rings ${AlarmPlan.dayWord(next, now, ZoneId.systemDefault())} at ${fmtTime(next)}", Modifier.testTag("alarmStatus"))
    }
}

/** The days the alarm rings on: seven round toggles, Monday first. */
@Composable
private fun DayPicker(days: Set<Int>, onChange: (Set<Int>) -> Unit) {
    Row(Modifier.fillMaxWidth()) {
        DayOfWeek.entries.forEach { d ->
            val on = d.value in days
            val name = d.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            Box(
                Modifier.weight(1f).height(48.dp).clip(CircleShape)
                    .toggleable(on, role = Role.Checkbox) { onChange(if (it) days + d.value else days - d.value) }
                    .semantics { contentDescription = name },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape)
                        .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        name.take(1), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.labelLarge,
                        color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * The things that can stop an alarm on a real phone, each checked live, with a fix button,
 * plus a real end-to-end test alarm.
 */
@Composable
private fun AlarmReliabilityCard() {
    val context = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(1500); tick++ } }
    val testAt by WakeAlarm.testAt.collectAsState()
    @Suppress("UNUSED_VARIABLE") val refresh = tick // re-check while the screen is open
    val pm = context.getSystemService(PowerManager::class.java)
    val unrestricted = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
    val exact = Build.VERSION.SDK_INT < 31 || context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() == true
    val fullScreen = Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    val audio = context.getSystemService(AudioManager::class.java)
    val alarmVolume = audio?.let { it.getStreamVolume(AudioManager.STREAM_ALARM) * 100 / it.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1) } ?: 100

    fun open(intent: Intent) = runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    val pkg = Uri.parse("package:${context.packageName}")

    Text("Alarm checks", style = MaterialTheme.typography.titleSmall)
    CheckRow(unrestricted, "Battery: Bear allowed to run overnight", "Allow") {
        @SuppressLint("BatteryLife")
        val i = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)
        open(i)
    }
    CheckRow(notifications, "Notifications on", "Turn on") {
        open(Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName))
    }
    CheckRow(exact, "Alarms allowed", "Allow") {
        if (Build.VERSION.SDK_INT >= 31) open(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg))
    }
    CheckRow(fullScreen, "Alarm can show on the lock screen", "Allow") {
        if (Build.VERSION.SDK_INT >= 34) open(Intent(AndroidSettings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg))
    }
    CheckRow(alarmVolume >= 30, if (alarmVolume >= 30) "Alarm volume $alarmVolume%" else "Alarm volume is low ($alarmVolume%): Bear raises it to 60% while ringing", null) {}
    Gap(4)
    TextButton(onClick = { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com"))) }) { Text("Phone-specific battery tips ›") }
    OutlinedButton(onClick = { WakeAlarm.scheduleTest(context, System.currentTimeMillis() + 60_000L) }, Modifier.fillMaxWidth().testTag("testAlarm")) {
        Text(testAt?.let { "Test alarm set for ${fmtTime(it)}: lock your phone" } ?: "Test the alarm (rings in 1 minute)")
    }
}

@Composable
private fun CheckRow(ok: Boolean, label: String, fixLabel: String?, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "!", Modifier.width(22.dp), color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!ok && fixLabel != null) TextButton(onClick = onFix) { Text(fixLabel) }
    }
}

@Composable
private fun NightRow(s: Sleep, onClick: () -> Unit) {
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    fmtHours(SleepNights.asleepMin(s) ?: 0) + (s.quality?.let { " · felt $it/5" } ?: ""),
                    style = MaterialTheme.typography.titleMedium,
                )
                Muted("${fmtDateTime(s.bedAt)} → ${fmtTime(s.wakeAt ?: s.bedAt)}" + (s.snoreMin?.takeIf { it > 0 }?.let { " · snoring $it min" } ?: ""))
            }
            Text("›", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun ManualSleepCard() {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    var hours by remember { mutableStateOf("") }
    var quality by remember { mutableStateOf<Int?>(null) }
    SectionCard("Log last night") {
        NumberField(hours, { hours = it }, "Hours slept", Modifier.fillMaxWidth())
        Gap(4)
        RatingRow(quality, { quality = it })
        Gap(8)
        BigButton("Save", secondary = true, enabled = Calc.parseNumber(hours) != null, onClick = {
            val h = Calc.parseNumber(hours) ?: return@BigButton
            scope.launch {
                val wake = LocalDate.now().atTime(7, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                dao.insertSleep(Sleep(bedAt = wake - (h * 3600_000).toLong(), wakeAt = wake, quality = quality))
                hours = ""; quality = null
            }
        })
    }
}

@Composable
fun SleepNightScreen(id: Long, nav: Nav) {
    val dao = Graph.dao
    val scope = rememberCoroutineScope()
    val sleep by dao.sleepFlow(id).collectAsState(initial = null)
    val samples by dao.sleepSamplesFlow(id).collectAsState(initial = emptyList())
    var confirm by remember { mutableStateOf(false) }
    val s = sleep
    LogScaffold("Night", nav) {
        if (s == null) return@LogScaffold
        val inBed = ((s.wakeAt ?: System.currentTimeMillis()) - s.bedAt) / 60_000
        val asleep = SleepNights.asleepMin(s)
        item {
            SectionCard {
                Text(fmtDate(s.bedAt), style = MaterialTheme.typography.titleMedium)
                Muted("${fmtTime(s.bedAt)} → ${s.wakeAt?.let { fmtTime(it) } ?: "now"}" + if (s.tracked) " · ${fmtHours(inBed)} in bed" else "")
                Gap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    asleep?.let { Big(fmtHours(it), "Asleep") }
                    s.snoreMin?.let { Big("$it min", "Snoring") }
                    s.quality?.let { Big("$it/5", "Felt") }
                }
            }
        }
        if (samples.isNotEmpty()) {
            val step = SleepSamples.stepMin(samples.map { it.at })
            val night = if (step == 1) SleepAnalysis.summarise(samples.map { it.movement }, emptyList()) else null
            item {
                SectionCard("Movement") {
                    MovementStrip(samples.map { it.movement }, step)
                    TimeAxis(samples.first().at, samples.last().at + step * 60_000L)
                    Gap(8)
                    night?.let { StatLine("Settled after", "${it.settledAfter} min") }
                    s.awakeMin?.let { StatLine("Awake in all", "about $it min") }
                    night?.let { StatLine("Moved while asleep", if (it.restless == 1) "once" else "${it.restless} times") }
                    HowItWorks {
                        Muted("The phone feels the mattress move, so it can tell when you were settling, tossing or up (the lighter bands). It can't tell deep sleep from REM, so Bear no longer shows stages or a score. Lying awake without moving looks like sleep, so the hours can read a little high.")
                    }
                }
            }
            item {
                SectionCard("Snoring & noise") {
                    SnoreBars(samples.map { it.snoreSec / step }, samples.map { it.noiseDb })
                    TimeAxis(samples.first().at, samples.last().at + step * 60_000L)
                    Muted("Bars: seconds of snoring per minute · line: loudness")
                }
            }
        } else if (!s.tracked) {
            item { Muted("Logged manually, so there's no overnight graph.") }
        }
        item { DangerTextButton("Delete this night") { confirm = true } }
    }
    if (confirm) ConfirmDialog("Delete this night?", "Its graph is deleted too.", onConfirm = {
        scope.launch {
            dao.deleteSleepSamples(id)
            dao.deleteSleepRow(id)
            nav.back()
        }
    }, onDismiss = { confirm = false })
}

@Composable
private fun Big(value: String, label: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Muted(label)
    }
}

/**
 * The night as a strip: a bar for each minute you moved (taller for bigger movements, on a log
 * scale because they range from 5 to thousands), over lighter bands where you were awake.
 */
@Composable
private fun MovementStrip(movement: List<Float>, step: Int) {
    val moved = remember(movement) { SleepAnalysis.moved(movement) }
    // The awake rule counts minutes, so it only fits minute-by-minute data.
    val awake = remember(movement, step) { if (step == 1) SleepAnalysis.awake(movement) else List(movement.size) { false } }
    val bar = MaterialTheme.colorScheme.primary
    val band = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
    val base = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = "Movement through the night" }) {
        if (movement.isEmpty()) return@Canvas
        val w = size.width / movement.size
        movement.forEachIndexed { i, m ->
            if (awake[i]) drawRect(band, Offset(i * w, 0f), Size(w + 0.5f, size.height))
            if (moved[i]) {
                val h = (ln(1f + m) / ln(1001f)).coerceIn(0.1f, 1f) * size.height
                drawRect(bar, Offset(i * w, size.height - h), Size(w.coerceAtLeast(2f), h))
            }
        }
        drawLine(base, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
    }
}

@Composable
private fun TimeAxis(from: Long, to: Long) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(from, (from + to) / 2, to).forEach { Text(fmtTime(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun SnoreBars(snoreSec: List<Int>, noise: List<Float>) {
    val bar = MaterialTheme.colorScheme.tertiary
    val line = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        if (snoreSec.isEmpty()) return@Canvas
        val w = size.width / snoreSec.size
        snoreSec.forEachIndexed { i, s ->
            val h = (s / 60f).coerceIn(0f, 1f) * size.height
            if (h > 0) drawRect(bar, Offset(i * w, size.height - h), Size(w.coerceAtLeast(1f), h))
        }
        val maxDb = (noise.maxOrNull() ?: 0f).coerceAtLeast(1f)
        var prev: Offset? = null
        noise.forEachIndexed { i, db ->
            val p = Offset(i * w + w / 2, size.height - (db / maxDb) * size.height)
            prev?.let { drawLine(line.copy(alpha = 0.6f), it, p, 2f) }
            prev = p
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlarmTimeDialog(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val t = runCatching { LocalTime.parse(current) }.getOrDefault(LocalTime.of(6, 30))
    val state = rememberTimePickerState(initialHour = t.hour, initialMinute = t.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Wake me at") },
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick("%02d:%02d".format(state.hour, state.minute)) }) { Text("Set alarm") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun soundTitle(context: Context, picked: String?): String {
    if (picked.isNullOrBlank()) return "Phone's default alarm"
    return runCatching { RingtoneManager.getRingtone(context, Uri.parse(picked))?.getTitle(context) }.getOrNull() ?: "Custom sound"
}

/** Pick the alarm sound from the phone's own alarm tones, and preview it at alarm volume. */
@Composable
private fun AlarmSoundRow(picked: String?, onPicked: (String) -> Unit) {
    val context = LocalContext.current
    var preview by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { preview?.release() } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            onPicked(uri?.toString() ?: "")
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Alarm sound")
            Muted(soundTitle(context, picked) + " · plays at alarm volume, getting louder")
        }
    }
    Row {
        TextButton(onClick = {
            picker.launch(
                Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Alarm sound")
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, SleepTracker.alarmSound(context, picked))
            )
        }) { Text("Change sound") }
        TextButton(onClick = {
            preview?.release()
            val uri = SleepTracker.alarmSound(context, picked)
            preview = uri?.let {
                runCatching {
                    MediaPlayer().apply {
                        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                        setDataSource(context, it)
                        prepare()
                        start()
                    }
                }.getOrNull()
            }
        }) { Text("Test sound") }
        if (preview != null) TextButton(onClick = { preview?.release(); preview = null }) { Text("Stop") }
    }
    // Stop the preview by itself after 6 seconds.
    LaunchedEffect(preview) {
        val p = preview ?: return@LaunchedEffect
        delay(6_000)
        if (preview === p) { p.release(); preview = null }
    }
}
