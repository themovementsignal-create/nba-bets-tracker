package com.muir.bear

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.Workout
import com.muir.bear.data.WorkoutSet
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import java.io.File

/**
 * Walks through every screen like a user would, doing a real workout and a few logs, and saves a
 * screenshot of each step. CI runs this on an emulator so problems show up before the phone install.
 */
@RunWith(AndroidJUnit4::class)
class UiTourTest {

    private val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.ACTIVITY_RECOGNITION,
    )
    private val compose = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain.outerRule(permissions).around(compose)

    private var shotIndex = 0

    /**
     * On slow CI emulators the system launcher sometimes stops responding and Android shows an
     * "isn't responding" dialog over the app. That's the emulator, not Bear: tap its "Wait" so
     * screenshots show the app. Only a system window that says "isn't responding" is touched.
     */
    private fun dismissSystemAnrDialog() {
        val ua = InstrumentationRegistry.getInstrumentation().uiAutomation
        ua.serviceInfo = ua.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        for (w in ua.windows) {
            val root = w.root ?: continue
            if (root.packageName?.toString() != "android") continue
            if (root.findAccessibilityNodeInfosByText("isn't responding").isEmpty()) continue
            root.findAccessibilityNodeInfosByText("Wait").forEach { it.performAction(AccessibilityNodeInfo.ACTION_CLICK) }
            Log.i("UiTour", "Dismissed a system 'isn't responding' dialog")
            Thread.sleep(500)
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        runCatching { dismissSystemAnrDialog() }
        Thread.sleep(400)
        val bmp: Bitmap? = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "screens").apply { mkdirs() }
        val file = File(dir, "%02d-%s.png".format(shotIndex++, name))
        if (bmp != null) file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
        Log.i("UiTour", "screenshot ${file.name}")
    }

    private fun waitFor(text: String, timeout: Long = 15_000) {
        compose.waitUntil(timeout) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(text: String) {
        waitFor(text)
        compose.onAllNodesWithText(text).onFirst().performClick()
        compose.waitForIdle()
    }

    /** The tick (or start) of the nth set on the page, counted from the top. */
    private fun tick(n: Int) {
        compose.onAllNodesWithTag("tick")[n].performClick()
        compose.waitForIdle()
    }

    /** Waits until [name]'s card is the one on top. */
    private fun waitForTop(name: String) = compose.waitUntil(15_000) {
        compose.onAllNodesWithContentDescription("Options for $name").fetchSemanticsNodes().isNotEmpty()
    }

    private fun tapInDialog(text: String) {
        compose.onNode(hasText(text) and hasAnyAncestor(isDialog())).performClick()
        compose.waitForIdle()
    }

    private fun tab(label: String) {
        compose.onNode(hasText(label) and hasClickAction() and isTabLike()).performClick()
        compose.waitForIdle()
    }

    /** For something that loads and may be further down than the phone shows: a list only builds what's near the screen. */
    private fun waitToScroll(text: String) = compose.waitUntil(15_000) { runCatching { scrollTo(text) }.isSuccess }

    /** Bottom navigation items have the Tab role. */
    private fun isTabLike() = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text))
        compose.waitForIdle()
    }

    /** Hides the keyboard without needing window focus (system pop-ups on the emulator can steal it). */
    private fun hideKeyboard() {
        compose.activityRule.scenario.onActivity {
            WindowCompat.getInsetsController(it.window, it.window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        compose.waitForIdle()
    }

    private fun back() {
        hideKeyboard()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    private fun openFromMore(label: String, screenName: String, then: () -> Unit = {}) {
        tab("More")
        scrollTo(label)
        tap(label)
        shot(screenName)
        then()
        back()
    }

    /** Opens a waiting exercise's two buttons and brings it to the top. */
    private fun doNow(name: String) {
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(name))
        compose.onAllNodes(hasTestTag("waiting") and hasText(name)).onFirst().performClick()
        waitFor("Do this now")
        scrollTo("Do this now")
        tap("Do this now")
        waitForTop(name)
        compose.waitForIdle()
    }

    /** An each-side hold and a hang back to back: both sides count, then the partner's turn, then the rest. */
    private fun holdsInASuperset() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val timer = com.muir.bear.timer.RestTimer
        val dao = Graph.dao
        val wid = runBlocking {
            val side = dao.insertExercise(Exercise(name = "Tour Side Plank", type = ExerciseType.TIMED, restSeconds = 60))
            val hang = dao.insertExercise(Exercise(name = "Tour Hang", type = ExerciseType.TIMED, restSeconds = 60))
            dao.insertWorkout(Workout(name = "Holds", startedAt = System.currentTimeMillis())).also { w ->
                for (i in 0..1) {
                    dao.insertSet(WorkoutSet(workoutId = w, exerciseId = side, exerciseOrder = 0, setIndex = i, target = "20s/side", superset = "A"))
                    dao.insertSet(WorkoutSet(workoutId = w, exerciseId = hang, exerciseOrder = 1, setIndex = i, target = "30s", superset = "A"))
                }
            }
        }
        tab("Train")
        tap("Holds")
        waitFor("Tour Side Plank")
        tick(0)
        waitFor("Side 1 of 2")
        shot("workout-hold-side-1")
        timer.skip(context)
        waitFor("Switch sides")
        shot("workout-hold-switch")
        timer.skip(context)
        waitFor("Side 2 of 2")
        assertTrue("not ticked until both sides are done", runBlocking { dao.sets(wid).none { it.completed } })
        timer.skip(context)
        // Mid-superset: ticked, with no rest until the partner has had its turn.
        compose.waitUntil(10_000) { runBlocking { dao.sets(wid).count { it.completed } } == 1 }
        assertNull(timer.state.value)
        shot("workout-hold-partner-next")
        tick(1)
        waitFor("Work")
        timer.skip(context)
        waitFor("Rest, then")
        waitFor("Round 2 of 2")
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Round 2: 20s", substring = true).fetchSemanticsNodes().isNotEmpty() }
        assertTrue("the round starts again by hand", timer.state.value!!.upNext.isEmpty())
        shot("workout-hold-round-rest")
        timer.stop(context)
        back()
        runBlocking { com.muir.bear.ui.Actions.deleteWorkout(wid) }
    }

    @Test
    fun tour() {
        Log.i("UiTour", "start")
        com.muir.bear.ui.Motion.animateLists = false
        // Home first (seed data loads in the background).
        compose.waitForIdle()
        shot("home-empty")

        // ---- Train: start Session 1, log sets, finish ----
        tab("Train")
        waitFor("Session 1 · Athletic Lower")
        shot("train")
        tap("Start")
        waitFor("Trap Bar Deadlift")
        shot("workout-start")

        // Type a weight into set 1, tick it, tick set 2 (uses the set above as placeholder).
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("100")
        compose.waitForIdle()
        shot("workout-typing")
        hideKeyboard()
        tick(0)
        tick(1)
        hideKeyboard()
        compose.waitForIdle()
        shot("workout-inline-rest-timer")
        // Optional effort for the set just ticked.
        compose.onNodeWithContentDescription("Effort 8").performClick()
        waitFor("@8")
        shot("workout-rpe")
        // Big clock from the dock: ring, −15/+30, Skip.
        compose.onNodeWithTag("restPill").performClick()
        waitFor("Back to the workout")
        shot("rest-timer-dialog")
        // In the dialog: the dock has its own "Skip" button underneath.
        tapInDialog("+30 s")
        tapInDialog("Skip")

        // Tick the last set, cut its rest short and hear the buzzer; then the exercise folds to one line and the next is on top.
        tick(2)
        compose.waitForIdle()
        val left = com.muir.bear.timer.RestTimer.state.value?.let { (it.endAt - System.currentTimeMillis()) / 1000 } ?: 0L
        com.muir.bear.timer.RestTimer.adjust(InstrumentationRegistry.getInstrumentation().targetContext, -(left - 3).toInt())
        compose.waitForIdle()
        shot("workout-shot-clock")
        waitFor("Time", 20_000)
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Options for Trap Bar Deadlift").fetchSemanticsNodes().isEmpty() && compose.onAllNodesWithText("Time").fetchSemanticsNodes().isEmpty() }
        shot("workout-folded")
        // A finished exercise opens again where it is, and closes.
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("done"))
        compose.onAllNodesWithTag("done").onFirst().performClick()
        waitFor("Close")
        shot("workout-reopened")
        tap("Close")
        compose.onNode(hasScrollToNodeAction()).performScrollToIndex(0)

        // Exercise menu → plate calculator.
        compose.onAllNodesWithText("⋮").onFirst().performClick()
        compose.waitForIdle()
        shot("exercise-menu")
        tap("Plate calculator")
        shot("plate-calculator-dialog")
        tapInDialog("Close")

        tap("Finish")
        waitFor("Session RPE (how hard was it overall?)")
        tapInDialog("7")
        shot("finish-dialog")
        tapInDialog("Finish")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Delete").fetchSemanticsNodes().isNotEmpty() }
        shot("workout-summary")
        back()

        // ---- History ----
        tab("History")
        waitFor("Workouts")
        shot("history")
        tap("Exercises")
        scrollTo("Trap Bar Deadlift")
        tap("Trap Bar Deadlift")
        waitFor("Every session")
        shot("exercise-detail")
        tap("All")
        shot("exercise-detail-all")
        back()

        // ---- Second Session 1: Previous shows last time's numbers; beating them is a PR ----
        tab("Train")
        tap("Start")
        waitFor("100 × 5")
        shot("workout-previous-numbers")
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("110")
        compose.waitForIdle()
        tick(0)
        compose.waitUntil(15_000) { compose.onAllNodesWithContentDescription("Record").fetchSemanticsNodes().isNotEmpty() }
        hideKeyboard()
        compose.waitForIdle()
        shot("workout-live-pr")
        // Stairmaster inside a workout: minutes × floors.
        scrollTo("+ Add exercise")
        tap("+ Add exercise")
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Stair")
        compose.waitForIdle()
        tapInDialog("Stairmaster")
        // It waits at the end of the list: do it now, then have the lift back on top.
        doNow("Stairmaster")
        waitFor("FLOORS")
        shot("workout-stairmaster")
        // Together with another exercise, and apart again.
        val partner = compose.onAllNodesWithTag("waiting").onFirst()
        partner.performClick()
        waitFor("Do with Stairmaster")
        shot("workout-waiting-open")
        tap("Do with Stairmaster")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("2 exercises", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("workout-made-superset")
        tap("Split up")
        waitForTop("Stairmaster")
        // While the rest runs the dock shows the clock, and Finish is at the end of the page.
        if (com.muir.bear.timer.RestTimer.state.value != null) { scrollTo("Finish workout"); tap("Finish workout") } else tap("Finish")
        waitFor("Session RPE (how hard was it overall?)")
        tapInDialog("8")
        tapInDialog("Finish")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("PRs").fetchSemanticsNodes().isNotEmpty() }
        shot("workout-summary-pr")
        back()
        tab("History")
        waitFor("Best set")
        shot("history-two-workouts")
        holdsInASuperset()

        // ---- Logs ----
        openFromMore("Morning check-in", "checkin") {
            compose.onAllNodesWithText("4")[0].performClick()
            compose.onAllNodesWithText("2")[1].performClick()
            compose.onAllNodesWithText("4")[2].performClick()
            compose.waitForIdle()
            shot("checkin-filled")
            tap("Save") // returns to More; the back() after this goes to the Today tab, which is fine.
        }
        openFromMore("Sleep", "sleep") {
            // Tapping the big alarm time opens the in-app time picker.
            compose.onNodeWithTag("alarmTime").performClick()
            waitFor("Wake me at")
            shot("sleep-alarm-time-picker")
            tapInDialog("Set alarm")
            // Set there and then, tracking or not, and the screen says when it will ring.
            compose.waitUntil(10_000) { compose.onAllNodesWithText("Set: rings", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shot("sleep-alarm-set")
            waitFor("Alarm sound")
            scrollTo("🌙 Start sleep tracking") // below the fold now the alarm card has more settings
            tap("🌙 Start sleep tracking")
            waitFor("Tracking your sleep 🌙")
            waitFor("Change alarm time")
            // Let the tracker record a couple of minutes (movement, loudness, snore model).
            Thread.sleep(125_000)
            compose.waitForIdle()
            shot("sleep-tracking")
            tap("Stop · I'm awake")
            // Up before the alarm: the morning check-ins open too.
            waitFor("Good morning")
            shot("morning-after-stop")
            back()
            waitFor("Good morning — how did you sleep?")
            shot("sleep-morning")
            tap("See last night ›")
            waitFor("Awake in all")
            shot("sleep-night-detail")
            back()
            waitFor("Good morning — how did you sleep?")
            compose.onAllNodesWithText("4")[0].performClick()
            compose.waitForIdle()
            shot("sleep-rated")
            // Stopped after two minutes, so the alarm is still on. Off now, so it can't ring mid-tour.
            compose.onNodeWithTag("alarmSwitch").performClick()
            compose.waitUntil(10_000) { com.muir.bear.sleep.WakeAlarm.nextAt(compose.activity) == null }
        }
        openFromMore("Morning HRV", "hrv") {
            tap("Tips")
            waitFor("Hide tips")
            shot("hrv-tips")
        }
        openFromMore("Bodyweight", "bodyweight") {
            compose.onAllNodes(hasSetTextAction())[0].performTextInput("99.2")
            tap("Save")
            waitFor("7-day average")
            shot("bodyweight-saved")
        }
        openFromMore("Protein", "protein") {
            tap("Protein shake · 30g")
            waitFor("30 g")
            shot("protein-added")
        }
        openFromMore("Supplements", "supplements") {
            tap("Creatine")
            waitFor("Today: 1 of 4 taken")
            shot("supplements-ticked")
            // Daily reminder for the first supplement, then a one-off "in 15 min".
            compose.onAllNodesWithText("Remind").onFirst().performClick()
            compose.waitForIdle()
            shot("supplement-reminder-time")
            tapInDialog("Every day")
            waitFor("⏰ 08:00")
            scrollTo("15 min")
            tap("15 min")
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Reminder at", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shot("supplement-reminders")
            tap("Cancel") // don't let it pop up over later screenshots
        }
        // What "I'm up" on the alarm opens: the morning check-ins on one screen.
        MainActivity.openRequest.value = "morning"
        waitFor("Good morning")
        shot("morning")
        scrollTo("Morning HRV")
        scrollTo("Done")
        shot("morning-bottom")
        tap("Done")
        openFromMore("Sauna", "sauna") {
            tap("Save 45 min session")
            waitFor("Saved ✓")
            shot("sauna-saved")
        }
        openFromMore("NEAT · treadmill", "neat") {
            tap("Start timer")
            waitFor("Stop & save")
            shot("neat-running")
            tap("Stop & save")
            waitFor("Start timer")
        }
        openFromMore("Conditioning", "activity") {
            tap("Rower")
            tap("Bike")
            compose.onAllNodesWithText("7")[0].performClick()
            tap("Save")
            waitFor("Saved ✓")
            shot("activity-saved")
            // Stairmaster: floors from the console, then the weekly summary card appears.
            tap("Bike")
            tap("Stairmaster")
            compose.onAllNodes(hasSetTextAction())[1].performTextInput("120")
            hideKeyboard()
            waitFor("Floors climbed (from the console)")
            shot("stairmaster-entry")
            compose.onAllNodesWithText("7")[0].performClick()
            tap("Save")
            waitFor("120 floors this week")
            shot("stairmaster-saved")
        }
        // ---- Fuel: the chip on Today opens the Fuel page (the shake rule ticked itself after the workouts) ----
        tab("Today")
        waitToScroll("Fuel")
        shot("home-fuel-chip")
        tap("Fuel")
        waitFor("Protein at every meal")
        tap("Protein at every meal")
        waitFor("Ticked for you · tap to change")
        shot("fuel-today")
        back()
        openFromMore("Fuel", "fuel-week") {
            scrollTo("Score")
            waitFor("Score", timeout = 5_000)
            scrollTo("Snack list")
            tap("Snack list")
            waitFor("Barebells bar")
            shot("snack-list")
            compose.onAllNodesWithText("Log")[0].performClick()
            waitFor("Logged ✓")
            shot("snack-logged")
            back()
            scrollTo("Fuel settings")
            tap("Fuel settings")
            waitFor("Prompt me")
            shot("fuel-settings")
            back()
        }
        openFromMore("Insights", "insights") {
            scrollTo("Fitness and fatigue")
            shot("insights-load")
            scrollTo("Hard sets per muscle")
            scrollTo("Strength trends")
            shot("insights-bottom")
        }
        openFromMore("Weekly summary", "weekly") {
            // Further down than a phone shows, and a list only builds what's near the screen.
            waitFor("Load by day")
            scrollTo("Body and habits")
            scrollTo("Copy as text")
            shot("weekly-bottom")
        }
        openFromMore("Training report", "report") {
            waitFor("sessions a week")
            shot("report-glance")
            scrollTo("Share report")
            // The text itself, behind "Show report text": it must be the report, not an error.
            scrollTo("Show report text ›")
            tap("Show report text ›")
            compose.waitUntil(15_000) { compose.onAllNodes(hasText("# Bear training report", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            scrollTo("Hide report text")
            shot("report-preview")
        }
        // The block's main lifts and the muscles to push.
        openFromMore("This block", "block") {
            compose.waitUntil(15_000) { compose.onAllNodesWithText("Use these", substring = true).fetchSemanticsNodes().isNotEmpty() }
            shot("block-suggested")
            compose.onNode(hasText("Use these", substring = true)).performClick()
            waitFor("Change")
            for (m in listOf("lats", "hamstrings")) {
                compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("push-$m"))
                compose.onNodeWithTag("push-$m").performClick()
                compose.waitForIdle()
            }
            scrollTo("Done")
            tap("Done")
            shot("block-left-this-week")
            compose.onNode(hasScrollToNodeAction()).performScrollToIndex(0)
            shot("block-main-lifts")
        }
        openFromMore("Niggles", "niggles")
        openFromMore("Gear", "gear")
        openFromMore("Plate calculator & bars", "plates")
        openFromMore("Gyms & travel mode", "venues")
        openFromMore("Jump height test", "jump")
        openFromMore("Targets & settings", "settings")
        openFromMore("Backup, export & import", "backup")
        openFromMore("Error log", "errors")
        openFromMore("About", "about")
        openFromMore("Exercise library", "library")

        // ---- Dashboard with data ----
        tab("Today")
        compose.waitForIdle()
        shot("home-filled-top")
        // Tap one part of the ring for the reason behind its colour.
        tap("Soreness")
        shot("home-readiness-card")
        // Through its link: the card is a window of its own, which this back() can't reach.
        tap("Check-in ›")
        waitFor("Morning check-in")
        back()
        // Sets put aside here are waiting in the next session.
        scrollTo("Left this week")
        shot("home-left-this-week")
        // Late in the week there's something to add; early, the coming sessions can cover it all.
        if (compose.onAllNodes(hasTestTag("add")).fetchSemanticsNodes().isNotEmpty()) {
            compose.onAllNodes(hasTestTag("add")).onFirst().performClick()
            compose.waitForIdle()
            scrollTo("Next session")
            waitFor("Added by you")
            shot("home-added")
        }
        scrollTo("Main lifts")
        shot("home-main-lifts")
        scrollTo("Sessions this month")
        scrollTo("Load this week")
        shot("home-filled-load")
        scrollTo("Sleep vs performance")
        shot("home-filled-bottom")
        // Edit Today: switch the (hidden by default) Gear tile on.
        scrollTo("Edit Today")
        tap("Edit Today")
        waitFor("Chips to show:")
        shot("edit-today")
        scrollTo("Gear")
        compose.onNodeWithTag("show-gear").performClick()
        compose.waitForIdle()
        back()
        waitFor("Next session")
        shot("home-edited")

        // ---- Travel mode: hotel gym swaps exercises automatically ----
        tab("Train")
        tap("Hotel gym ✈")
        tap("Start")
        waitFor("Session 1 · Athletic Lower · Hotel gym")
        shot("travel-workout")
        // Drag the first exercise down below the second (long-press its header, then slide).
        compose.onAllNodesWithTag("exerciseHeader")[0].performTouchInput {
            down(center)
            advanceEventTime(1_000)
            repeat(45) { moveBy(Offset(0f, 40f)); advanceEventTime(16) }
            up()
        }
        compose.waitForIdle()
        compose.waitUntil(10_000) {
            val first = compose.onAllNodesWithText("DB Romanian Deadlift").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
            val second = compose.onAllNodesWithText("Bulgarian Split Squat").fetchSemanticsNodes().firstOrNull()?.boundsInRoot?.top
            first != null && second != null && first > second
        }
        shot("travel-workout-reordered")
        scrollTo("Discard workout")
        tap("Discard workout")
        tapInDialog("Discard")
        tab("Train")
        tap("Main gym")
        shot("train-end")

        // Import templates: the screen, then the example file through the real import path.
        scrollTo("Import templates (CSV or JSON)")
        tap("Import templates (CSV or JSON)")
        waitFor("Choose file…")
        shot("import-templates")
        // Hand it the example file as if picked, review it, import.
        com.muir.bear.ui.TemplateFile.pending.value = com.muir.bear.io.DataIO.TEMPLATE_EXAMPLE_CSV
        waitFor("Review before importing")
        shot("import-review")
        scrollTo("Import 2 templates")
        shot("import-review-bottom")
        tap("Import 2 templates")
        compose.waitUntil(15_000) { compose.onAllNodesWithText("Added:", substring = true).fetchSemanticsNodes().isNotEmpty() }
        shot("import-done")
        back()
        Thread.sleep(1_500)
        scrollTo("Session 3 · Full Body")
        shot("train-imported")

        // The imported session in a workout: warm-up and superset show up, ticking a superset
        // partner goes straight on (no rest), the last of the round rests.
        val sessionId = kotlinx.coroutines.runBlocking {
            com.muir.bear.Graph.dao.allTemplates().first { it.name == "Session 3 · Full Body" }.id
        }
        kotlinx.coroutines.runBlocking { com.muir.bear.ui.Actions.startWorkout(sessionId) }
        scrollTo("Workout in progress")
        tap("Workout in progress")
        compose.waitUntil(15_000) { compose.onAllNodesWithTag("waiting").fetchSemanticsNodes().isNotEmpty() }
        shot("workout-imported-top")
        val round = hasTestTag("waiting") and hasText("+ Plank", substring = true)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(round)
        compose.onNode(round).performClick()
        scrollTo("Do this now")
        tap("Do this now")
        waitForTop("this round")
        shot("workout-superset")

        // An exercise that isn't in the library, made mid-session from the picker.
        scrollTo("+ Add exercise")
        tap("+ Add exercise")
        compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog())).performTextInput("Assault Bike")
        compose.waitForIdle()
        waitFor("Create \u201cAssault Bike\u201d")
        shot("add-exercise-create")
        tapInDialog("Create \u201cAssault Bike\u201d")
        waitFor("New exercise")
        shot("new-exercise-dialog")
        tapInDialog("Add")
        // Wait for it to be saved and added to this workout (the list item may be off screen).
        compose.waitUntil(15_000) {
            kotlinx.coroutines.runBlocking {
                val dao = com.muir.bear.Graph.dao
                val e = dao.exerciseByName("Assault Bike")
                e != null && dao.allSets().any { it.exerciseId == e.id && !it.completed }
            }
        }
        compose.waitForIdle()
        scrollTo("Assault Bike")
        shot("workout-custom-exercise")
        scrollTo("Discard workout")
        tap("Discard workout")
        tapInDialog("Discard")
        Log.i("UiTour", "done")
    }
}
