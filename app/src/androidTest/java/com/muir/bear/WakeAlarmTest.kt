package com.muir.bear

import android.Manifest
import android.app.AlarmManager
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.muir.bear.domain.AlarmPlan
import com.muir.bear.sleep.WakeAlarm
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The wake-up alarm end to end on a real Android system: scheduled with AlarmManager, fired by
 * Android (not by Bear's tracking), rings, snoozes and dismisses.
 */
@RunWith(AndroidJUnit4::class)
class WakeAlarmTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun waitUntil(timeoutMs: Long, what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(200)
        }
    }

    @After
    fun tidy() {
        // Silence anything still ringing and wait for it, so nothing from this test can reach
        // into the next one; then clear any pending alarm directly.
        if (WakeAlarm.ringing.value) {
            WakeAlarm.dismiss(context)
            waitUntil(10_000, "alarm to stop") { !WakeAlarm.ringing.value }
        }
        WakeAlarm.setPlan(context, null)
        WakeAlarm.cancel(context)
        WakeAlarm.cancelTest(context)
    }

    private fun androidsNext() = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime
    private fun localTime(at: Long) = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())

    /** A plan whose next ring is [hours] from now, every day. */
    private fun planIn(hours: Long) = AlarmPlan(java.time.LocalTime.now().plusHours(hours).withSecond(0).withNano(0), (1..7).toSet())

    @Test
    fun switchingTheAlarmOnSetsItWithAndroidAndOffClearsIt() {
        val plan = planIn(5)
        WakeAlarm.setPlan(context, plan)
        val at = WakeAlarm.nextAt(context)!!
        assertEquals(plan.time, localTime(at).toLocalTime())
        assertEquals(at, androidsNext())
        assertTrue(WakeAlarm.held(context))

        WakeAlarm.setPlan(context, null)
        assertNull(WakeAlarm.nextAt(context))
        assertNull(androidsNext())
    }

    @Test
    fun turningItOffSetsTomorrowsStraightAway() {
        WakeAlarm.setPlan(context, planIn(5))
        val planned = WakeAlarm.nextAt(context)!!
        // Smart wake: rings hours before the planned time, on a night that's being tracked.
        WakeAlarm.ringNow(context)
        waitUntil(30_000, "alarm to ring") { WakeAlarm.ringing.value }
        WakeAlarm.snooze(context)
        waitUntil(10_000, "snooze to silence it") { !WakeAlarm.ringing.value }
        assertTrue(WakeAlarm.isSnoozed(context))
        assertEquals(WakeAlarm.nextAt(context), androidsNext())

        WakeAlarm.dismiss(context)
        // Not today's again: the same time on the next day.
        waitUntil(10_000, "the next day's alarm") { !WakeAlarm.isSnoozed(context) }
        val next = WakeAlarm.nextAt(context)!!
        assertEquals(localTime(planned).toLocalDate().plusDays(1), localTime(next).toLocalDate())
        assertEquals(localTime(planned).toLocalTime(), localTime(next).toLocalTime())
        assertEquals(next, androidsNext())
        // And a restart doesn't bring today's back.
        WakeAlarm.restore(context)
        assertEquals(next, WakeAlarm.nextAt(context))
    }

    @Test
    fun dismissWithNothingRingingLeavesTheNextAlarmAlone() {
        WakeAlarm.setPlan(context, planIn(5))
        val at = WakeAlarm.nextAt(context)
        WakeAlarm.dismiss(context) // e.g. an old "I'm up" opened again from the recent apps
        Thread.sleep(2_000)
        assertEquals(at, WakeAlarm.nextAt(context))
        assertEquals(at, androidsNext())
    }

    @Test
    fun androidRingsTheAlarmThenSnoozeAndDismissWork() {
        // A real alarm for later is set too: testing must not touch it.
        WakeAlarm.setPlan(context, planIn(5))
        val real = WakeAlarm.nextAt(context)
        val at = System.currentTimeMillis() + 3_000
        WakeAlarm.scheduleTest(context, at)
        // Held by Android's alarm clock, not by Bear.
        assertEquals(at, androidsNext())

        waitUntil(30_000, "alarm to ring") { WakeAlarm.ringing.value }
        Log.i("WakeAlarmTest", "ringing; sound source = ${WakeAlarm.soundSource}")
        // Something must actually be playing (the bundled chime at the very least).
        assertTrue("no alarm sound played", WakeAlarm.soundSource != "none")

        WakeAlarm.snooze(context)
        waitUntil(10_000, "snooze to silence it") { !WakeAlarm.ringing.value }
        val snoozedTo = WakeAlarm.testAt.value!!
        assertTrue(snoozedTo - System.currentTimeMillis() in (WakeAlarm.SNOOZE_MIN - 1) * 60_000L..WakeAlarm.SNOOZE_MIN * 60_000L)

        WakeAlarm.dismiss(context)
        waitUntil(10_000, "dismiss to clear it") { WakeAlarm.testAt.value == null }
        assertEquals(real, WakeAlarm.nextAt(context))
        assertEquals(real, androidsNext())
    }

    @Test
    fun alarmSurvivesARebootBeforeUnlock() {
        // The alarm time is kept where Android can read it before you unlock after a reboot...
        val at = System.currentTimeMillis() + 2 * 60 * 60_000L
        WakeAlarm.schedule(context, at)
        val dp = context.createDeviceProtectedStorageContext().getSharedPreferences("bear_alarm", android.content.Context.MODE_PRIVATE)
        assertEquals(at, dp.getLong("next_at", -1L))
        // ...and the pieces that put it back and ring it are allowed to run then (direct boot).
        val pm = context.packageManager
        val flags = android.content.pm.PackageManager.MATCH_DIRECT_BOOT_AWARE or android.content.pm.PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        assertTrue(pm.getReceiverInfo(android.content.ComponentName(context, com.muir.bear.sleep.AlarmBootReceiver::class.java), flags).directBootAware)
        assertTrue(pm.getReceiverInfo(android.content.ComponentName(context, com.muir.bear.sleep.SleepAlarmReceiver::class.java), flags).directBootAware)
        assertTrue(pm.getServiceInfo(android.content.ComponentName(context, com.muir.bear.sleep.AlarmRingService::class.java), flags).directBootAware)
    }

    @Test
    fun restoreReArmsAPendingAlarm() {
        val at = System.currentTimeMillis() + 60 * 60_000L
        WakeAlarm.schedule(context, at)
        // Simulate Android having dropped it (reboot / force stop), then the boot receiver running.
        context.getSystemService(AlarmManager::class.java).cancel(
            android.app.PendingIntent.getBroadcast(
                context, 61, android.content.Intent(context, com.muir.bear.sleep.SleepAlarmReceiver::class.java),
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        WakeAlarm.restore(context)
        assertEquals(at, context.getSystemService(AlarmManager::class.java).nextAlarmClock?.triggerTime)
    }
}
