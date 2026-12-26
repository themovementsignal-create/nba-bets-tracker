package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartScaleTest {
    @Test fun ticksAreRoundAndFew() {
        assertEquals(listOf(160.0, 165.0, 170.0), ChartScale.ticks(157.0, 172.0))
        assertEquals(listOf(0.0, 5000.0, 10000.0), ChartScale.ticks(0.0, 12_400.0))
        assertEquals(listOf(80.0), ChartScale.ticks(80.0, 80.0))
    }

    @Test fun anyRangeGetsTwoToFiveInsideIt() {
        val r = java.util.Random(3)
        repeat(2_000) {
            val lo = r.nextDouble() * 500 - 50
            val hi = lo + 0.05 + r.nextDouble() * r.nextInt(3_000)
            val t = ChartScale.ticks(lo, hi)
            assertTrue("$lo..$hi: $t", t.size in 2..5 && t.first() >= lo - 1e-3 && t.last() <= hi + 1e-3)
        }
    }

    @Test fun labelsShowOnlyTheDecimalsNeeded() {
        assertEquals("50", ChartScale.label(50.0, listOf(45.0, 50.0)))
        assertEquals("8.0", ChartScale.label(8.0, listOf(7.5, 8.0)))
        assertEquals("10,000", ChartScale.label(10_000.0, listOf(5_000.0, 10_000.0)))
    }

    @Test fun aGoalFarAwayDoesNotFlattenTheLine() {
        assertTrue(ChartScale.worthShowing(83f, 86f, 82f))
        assertTrue(!ChartScale.worthShowing(83f, 86f, 98f))
        assertTrue(ChartScale.worthShowing(84f, 84f, 84.5f)) // steady weight, close goal
    }
}
