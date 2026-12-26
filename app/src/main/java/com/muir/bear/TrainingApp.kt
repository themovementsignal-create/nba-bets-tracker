package com.muir.bear

import android.app.Application
import android.os.UserManager
import android.content.IntentFilter
import android.content.Intent
import android.content.Context
import android.content.BroadcastReceiver
import androidx.core.content.ContextCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.muir.bear.data.AppDatabase
import com.muir.bear.data.TrainingDao
import com.muir.bear.data.MuscleData
import com.muir.bear.sleep.SleepTracker
import com.muir.bear.sleep.WakeAlarm
import com.muir.bear.data.addNewExercises
import com.muir.bear.data.migrateDataV2
import com.muir.bear.data.seedFuel
import com.muir.bear.data.raiseOldDefaults
import com.muir.bear.data.seedIfNeeded
import com.muir.bear.steps.Steps
import com.muir.bear.io.DataIO
import com.muir.bear.reminders.SupplementReminders
import com.muir.bear.timer.RestTimer
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** App-wide singletons. Kept deliberately simple: one database, one background scope. */
object Graph {
    lateinit var app: android.content.Context
    /** Opened on first use: after a reboot, before you unlock, the database can't be opened yet. */
    val db: AppDatabase by lazy { AppDatabase.build(app) }
    val dao: TrainingDao get() = db.dao()
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, e -> ErrorLog.log("BG", "Background task failed", e) }
    )
}

class TrainingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.app = applicationContext
        createChannels()
        // Make sure a pending wake-up alarm is armed (e.g. after the app was force-closed).
        WakeAlarm.restore(this)
        if (getSystemService(UserManager::class.java).isUserUnlocked) {
            startUnlocked()
        } else {
            // Rebooted and not unlocked yet: only the alarm runs now; everything else after unlock.
            ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    runCatching { unregisterReceiver(this) }
                    startUnlocked()
                }
            }, IntentFilter(Intent.ACTION_USER_UNLOCKED), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
    }

    private fun startUnlocked() {
        ErrorLog.init(this)
        WakeAlarm.restore(this)
        Graph.scope.launch {
            seedIfNeeded(Graph.db)
            migrateDataV2(Graph.db)
            addNewExercises(Graph.db)
            raiseOldDefaults(Graph.db)
            seedFuel(Graph.db)
            WakeAlarm.sync(this@TrainingApp)
            MuscleData.correctOnce()
            com.muir.bear.data.ExerciseTidy.tidyOnce { DataIO.backupBeforeTidy(this@TrainingApp) }
            MuscleData.fillMissing()
            // Give Android a moment to restart an interrupted tracker before tidying up old nights.
            kotlinx.coroutines.delay(5_000)
            SleepTracker.closeStaleNights(this@TrainingApp)
            SleepTracker.remeasureNights()
            DataIO.autoBackupIfDue(this@TrainingApp)
            SleepTracker.thinOldNights()
        }
        Steps.scheduleNightly(this)
        Graph.scope.launch { SupplementReminders.reschedule(this@TrainingApp) }
        Graph.scope.launch { com.muir.bear.fuel.FuelPrompt.reschedule(this@TrainingApp) }
        Graph.scope.launch { RestTimer.sound = RestTimer.soundFrom(Graph.dao.setting(com.muir.bear.data.Settings.REST_SOUND)) }
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TIMER, "Rest timer (running)", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_TIMER_DONE, "Rest timer finished", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SLEEP, "Sleep tracking (running)", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SLEEP_ALARM, "Wake-up alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                // The tracker plays the alarm itself; the channel stays silent to avoid a double sound.
                setSound(null, null)
                enableVibration(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SUPPS, "Supplement reminders", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_FUEL, "Afternoon snack prompt", NotificationManager.IMPORTANCE_DEFAULT)
        )
        // Only used if sleep tracking died overnight: this one makes the alarm sound itself.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_SLEEP_BACKUP, "Wake-up alarm (backup)", NotificationManager.IMPORTANCE_HIGH).apply {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                setSound(uri, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
                enableVibration(true)
            }
        )
    }

    companion object {
        const val CHANNEL_TIMER = "rest_timer"
        const val CHANNEL_TIMER_DONE = "rest_timer_done"
        const val CHANNEL_SLEEP = "sleep_tracking"
        const val CHANNEL_SLEEP_ALARM = "sleep_alarm"
        const val CHANNEL_SLEEP_BACKUP = "sleep_alarm_backup"
        const val CHANNEL_SUPPS = "supplement_reminders"
        const val CHANNEL_FUEL = "fuel_prompt"
    }
}
