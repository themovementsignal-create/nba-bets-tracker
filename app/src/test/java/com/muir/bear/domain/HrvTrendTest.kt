package com.muir.bear.domain

import com.muir.bear.domain.HrvTrend.Level
import com.muir.bear.domain.HrvTrend.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HrvTrendTest {
    /** Thirty mornings swinging between 40 and 62 ms (average 50 on the ln scale). */
    private val normal = (1L..30L).map { Reading(it, if (it % 2 == 0L) 40.0 else 62.5) }

    @Test fun oneBadMorningIsNotASignal() {
        val s = HrvTrend.status(normal.dropLast(1) + Reading(30, 28.0), 30)!!
        assertEquals(Level.NORMAL, s.level)
        assertEquals(7, s.mornings)
    }

    @Test fun aLowWeekIs() {
        val low = HrvTrend.status(normal.filter { it.day <= 23 } + (24L..30L).map { Reading(it, 36.0) }, 30)!!
        assertEquals(Level.LOW, low.level)
        assertEquals(36.0, low.week, 1e-6)
        assertTrue(low.week < low.low && low.low < low.high)
        assertEquals(Level.HIGH, HrvTrend.status(normal.filter { it.day <= 23 } + (24L..30L).map { Reading(it, 75.0) }, 30)!!.level)
    }

    @Test fun workedByHand() {
        // ln swings ±0.2231 about ln 50; over 30 days the SD is 0.2269, so normal is 50 × e^±0.1135.
        val s = HrvTrend.status(normal, 30)!!
        assertEquals(44.6, s.low, 0.1)
        assertEquals(56.0, s.high, 0.1)
    }

    @Test fun needsEnoughMornings() {
        assertNull(HrvTrend.status(normal.filter { it.day <= 13 }, 13))
        assertEquals(1, HrvTrend.morningsNeeded(normal.filter { it.day <= 13 }, 13))
        // A long history, but only two mornings this week.
        val gap = normal.filter { it.day <= 24 }
        assertNull(HrvTrend.status(gap, 29))
        assertEquals(1, HrvTrend.morningsNeeded(gap, 29))
        assertEquals(0, HrvTrend.morningsNeeded(normal, 30))
    }

    @Test fun nightShiftsHaveTheirOwnMorning() {
        val nights = normal.map { it.copy(hour = 16) }
        assertEquals(HrvTrend.status(normal, 30), HrvTrend.status(nights, 30))
        // For them it's the odd 6 am reading that doesn't belong; and 23:00 and 01:00 are two hours apart.
        assertEquals(HrvTrend.status(nights, 30), HrvTrend.status(nights + Reading(30, 150.0, hour = 6), 30))
        assertEquals(30, HrvTrend.daily(normal.map { it.copy(hour = if (it.day % 2 == 0L) 23 else 1) }).size)
    }

    @Test fun fewMorningsNeedABiggerChange() {
        val days = normal.filter { it.day <= 23 }
        fun week(n: Int) = HrvTrend.status(days + (31L - n..30L).map { Reading(it, 50.0) }, 30)!!
        val three = week(3); val seven = week(7)
        assertTrue(three.low < seven.low && three.high > seven.high)
    }

    @Test fun eveningAndUnclearReadingsAreLeftOut() {
        val junk = listOf(Reading(30, 150.0, hour = 20), Reading(29, 150.0, unclearPct = 13.0))
        assertEquals(HrvTrend.status(normal, 30), HrvTrend.status(normal + junk, 30))
        assertEquals(50.0, HrvTrend.average(listOf(Reading(1, 40.0), Reading(2, 62.5)) + junk)!!, 1e-6)
        assertNull(HrvTrend.average(listOf(Reading(29, 150.0, unclearPct = 13.0))))
        // Two readings on one morning count once.
        assertEquals(1, HrvTrend.daily(listOf(Reading(1, 50.0), Reading(1, 50.0))).size)
    }
}
