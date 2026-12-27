package com.muir.bear

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.muir.bear.ui.BarChart
import com.muir.bear.ui.GoalBar
import com.muir.bear.ui.Motion
import com.muir.bear.ui.Ring
import com.muir.bear.ui.RingArc
import com.muir.bear.ui.Spark
import com.muir.bear.ui.theme.BearTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Charts with their animations on, as on a phone. The screen tour runs with them off, so it can't tell when a
 * chart never finishes drawing itself in and stays empty.
 */
@RunWith(AndroidJUnit4::class)
class ChartMotionTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private var before = true
    private lateinit var view: View

    @Before fun moving() { before = Motion.animateLists; Motion.animateLists = true; compose.mainClock.autoAdvance = false }
    @After fun asItWas() { Motion.animateLists = before }

    private fun pass(ms: Int) = repeat(ms / 16) { compose.mainClock.advanceTimeByFrame(); compose.waitForIdle() }

    /** How much of [tag] is drawn in a bright colour (tracks and grid lines are dark). */
    private fun bright(tag: String): Int {
        val at = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        var n = 0
        compose.runOnUiThread {
            val b = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(b))
            for (y in at.top.toInt() until at.bottom.toInt()) for (x in at.left.toInt() until at.right.toInt()) {
                val c = b.getPixel(x, y)
                val high = maxOf(c shr 16 and 255, c shr 8 and 255, c and 255)
                val low = minOf(c shr 16 and 255, c shr 8 and 255, c and 255)
                if (high > 130 && high - low > 50) n++
            }
        }
        return n
    }

    @Test fun drawnEveryTimeYouComeBack() {
        var shown by mutableStateOf(true)
        val week = listOf(3f, 5f, 4f, 2f, 6f, 7f, 2f)
        compose.setContent {
            BearTheme {
                view = LocalView.current
                if (shown) LazyColumn {
                    item {
                        Column {
                            Ring((0..5).map { RingArc((it + 0.04f) / 6, (it + 0.96f) / 6, Color.Green) }, size = 160.dp, stroke = 6.dp, modifier = Modifier.testTag("ring"), track = false) {}
                            Column(Modifier.testTag("bars")) { BarChart(week, listOf("M", "T", "W", "T", "F", "S", "S"), value = { "$it" }) }
                            Spark(week.mapIndexed { i, v -> i.toLong() to v.toDouble() }, 0, 6, Modifier.size(120.dp, 40.dp).testTag("spark"))
                            GoalBar(0.6f, Modifier.testTag("goal"))
                        }
                    }
                }
            }
        }
        val parts = listOf("ring", "bars", "spark", "goal")
        pass(1_500)
        val full = parts.associateWith(::bright)
        assertTrue("drawn the first time: $full", full.values.all { it > 40 })
        for (visit in 1..3) {
            compose.runOnUiThread { shown = false }
            pass(64)
            compose.runOnUiThread { shown = true }
            pass(1_500)
            val now = parts.associateWith(::bright)
            assertTrue("visit $visit: $now, was $full", parts.all { now.getValue(it) > full.getValue(it) * 0.9 })
        }
    }
}
