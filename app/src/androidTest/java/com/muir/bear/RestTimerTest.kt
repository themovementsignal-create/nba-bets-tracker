package com.muir.bear

import android.Manifest
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.muir.bear.timer.RestTimer
import com.muir.bear.timer.RestTimerService
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The rest timer with the phone locked. An emulator's processor never really sleeps, so besides
 * finishing on time this checks what makes it work on a real phone: Bear holds the phone awake
 * while the countdown runs, sets a backup alarm, and lets go of both when it ends.
 */
@RunWith(AndroidJUnit4::class)
class RestTimerTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().readText()

    private fun heldAwake() = shell("dumpsys power").lines().any { "PARTIAL_WAKE_LOCK" in it && "bear:rest" in it }

    private fun waitUntil(timeoutMs: Long, what: String, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > end) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(100)
        }
    }

    @After
    fun wake() {
        RestTimer.stop(context)
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
    }

    @Test
    fun ringsOnTimeWithTheScreenOff() {
        RestTimer.start(context, 8, setId = 4242L)
        val endAt = RestTimer.state.value!!.endAt
        shell("input keyevent KEYCODE_SLEEP")
        waitUntil(5_000, "Bear to hold the phone awake") { heldAwake() }
        assertTrue("no backup alarm", pendingBackup())

        waitUntil(15_000, "rest to finish") { RestTimer.lastFinished.value?.setId == 4242L }
        val late = RestTimer.lastFinished.value!!.at - endAt
        assertTrue("finished $late ms after the end", late in -50L..1_500L)
        // A few seconds for the horn, then the phone may sleep again.
        waitUntil(12_000, "Bear to let the phone sleep") { !heldAwake() }
    }

    @Test
    fun stoppingLetsThePhoneSleep() {
        RestTimer.start(context, 60)
        waitUntil(5_000, "Bear to hold the phone awake") { heldAwake() }
        assertTrue("no backup alarm", pendingBackup())
        RestTimer.stop(context)
        waitUntil(5_000, "Bear to let the phone sleep") { !heldAwake() }
        assertFalse("the backup alarm is still set", pendingBackup())
    }

    /** Pending alarms are listed as "tag=…"; the dump's history of past ones isn't. */
    private fun pendingBackup(): Boolean = shell("dumpsys alarm").lines()
        .any { it.trim() == "tag=*walarm*:${RestTimerService.ACTION_CHECK}" }
}
