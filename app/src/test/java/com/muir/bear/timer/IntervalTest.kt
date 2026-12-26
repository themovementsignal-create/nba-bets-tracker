package com.muir.bear.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Timed sets run work → rest → next set's work on their own (e.g. 15 s on the bike, 45 s rest, ×3). */
class IntervalTest {
    @Test fun workRestWorkThenStop() {
        var s: RestTimer.State? = RestTimer.State(endAt = 15_000, totalSeconds = 15, setId = 1, work = true, restSeconds = 45, upNext = listOf(2L to 15, 3L to 20))
        val seen = mutableListOf<Triple<Long?, Boolean, Int>>()
        var now = 0L
        while (s != null) {
            seen += Triple(s.setId, s.work, s.totalSeconds)
            now = s.endAt
            s = RestTimer.after(s, now)?.also { assertEquals(now + it.totalSeconds * 1000L, it.endAt) }
        }
        assertEquals(
            listOf(Triple(1L, true, 15), Triple(1L, false, 45), Triple(2L, true, 15), Triple(2L, false, 45), Triple(3L, true, 20), Triple(3L, false, 45)),
            seen,
        )
    }

    @Test fun noRestGoesStraightToNextSet() {
        val s = RestTimer.State(0, 15, 1, work = true, restSeconds = 0, upNext = listOf(2L to 15))
        val n = RestTimer.after(s, 1_000)!!
        assertTrue(n.work)
        assertEquals(2L, n.setId)
        assertNull(RestTimer.after(n, 2_000))
    }

    @Test fun plainRestJustEnds() {
        assertNull(RestTimer.after(RestTimer.State(0, 90, 5), 90_000))
        val rest = RestTimer.after(RestTimer.State(0, 30, 5, work = true, restSeconds = 60), 30_000)!!
        assertFalse(rest.work)
        assertNull(RestTimer.after(rest, 90_000))
    }

    /** "20s/side" ×2, rest 60: side 1, change over, side 2, rest, and the same again. */
    @Test fun eachSideHoldsCountBothSides() {
        var s: RestTimer.State? = RestTimer.State(20_000, 20, 1, work = true, restSeconds = 60, upNext = listOf(2L to 20), side = 1)
        val seen = mutableListOf<String>()
        while (s != null) {
            seen += "${s.setId}:${if (s.switching) "switch" else if (s.work) "side${s.side}" else "rest"} ${s.totalSeconds}"
            s = RestTimer.after(s, s.endAt)
        }
        val gap = RestTimer.SWITCH_SECONDS
        assertEquals(listOf(1, 2).flatMap { listOf("$it:side1 20", "$it:switch $gap", "$it:side2 20", "$it:rest 60") }, seen)
    }

    @Test fun aHoldInTheMiddleOfASupersetJustEnds() {
        val hold = RestTimer.State(45_000, 45, 1, work = true, restSeconds = 0)
        assertNull("no rest until the round is over", RestTimer.after(hold, 45_000))
        val side = RestTimer.State(20_000, 20, 1, work = true, restSeconds = 0, side = 1)
        val second = RestTimer.after(RestTimer.after(side, 20_000)!!, 30_000)!!
        assertTrue(second.work && second.side == 2 && second.midSet)
        assertNull(RestTimer.after(second, 50_000))
    }

    @Test fun theClockNeverShowsMoreThanTheWhole() {
        val s = RestTimer.State(endAt = 100_000, totalSeconds = 20, setId = 1L, work = true)
        assertEquals("the screen's clock is a second behind", 20_000L, s.leftMs(78_900))
        assertEquals(5_000L, s.leftMs(95_000))
        assertEquals(0L, s.leftMs(100_500))
    }
}
