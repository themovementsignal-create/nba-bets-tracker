package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InsightsTest {
    private fun set(day: Long, rpe: Double?, warm: Boolean = false) =
        Insights.SetForVolume(day, listOf("quadriceps", "glutes"), listOf("hamstrings", "glutes"), rpe, warm)

    @Test fun hardSetsCountMainAsOneAndAlsoAsHalf() {
        val sets = listOf(set(10, 8.0), set(10, null), set(10, 6.0), set(10, 9.0, warm = true), set(20, 8.0))
        val m = Insights.setsPerMuscle(sets, 7, 13)
        assertEquals(2.0, m["quadriceps"]!!, 1e-9)
        assertEquals(2.0, m["glutes"]!!, 1e-9) // listed as main and also: counted once as main
        assertEquals(1.0, m["hamstrings"]!!, 1e-9)
    }

    @Test fun steadyTrainingIsBalancedFromTheStart() {
        val everyDay = Insights.fitnessFatigue((0L until 60L).map { it to 300.0 }, 59)
        everyDay.forEach { assertEquals(300.0, it.fitness, 1e-6); assertEquals(300.0, it.fatigue, 1e-6) }
        // Three sessions a week for two months: never "heavy fatigue" once there's a baseline.
        val loads = (0L until 60L).filter { it % 7 in listOf(0L, 2L, 4L) }.map { it to 350.0 }
        for (day in 28L..59L) {
            val into = Insights.carriedInto(Insights.fitnessFatigue(loads, day), day)
            val ratio = Insights.formRatio(into)!!
            assertTrue("day $day: $ratio", ratio in -0.3..0.4)
        }
    }

    @Test fun fatigueRisesAndClearsFasterThanFitness() {
        val steady = (0L until 42L).map { it to 200.0 }
        val harder = steady + (42L until 49L).map { it to 500.0 }
        val pushed = Insights.fitnessFatigue(harder, 48)
        assertEquals("Heavy fatigue: a lighter few days would help", Insights.formLabel(pushed))
        // A week off: fatigue drops much faster than fitness.
        val rested = Insights.fitnessFatigue(harder, 55)
        assertTrue(rested.last().fatigue < pushed.last().fatigue / 2)
        assertTrue(rested.last().fitness > pushed.last().fitness * 0.75)
        assertEquals("Fresh: fatigue has cleared", Insights.formLabel(rested))
    }

    @Test fun todayIsntARestDayUntilItsOver() {
        val loads = (0L until 40L step 2).map { it to 300.0 }
        val asOf39 = Insights.fitnessFatigue(loads, 39)
        val asOf40 = Insights.fitnessFatigue(loads, 40) // nothing logged yet on day 40
        assertEquals(Insights.formRatio(asOf39), Insights.formRatio(Insights.carriedInto(asOf40, 40)))
    }

    @Test fun aReadingNeedsFourWeeks() {
        val one = Insights.fitnessFatigue(listOf(0L to 300.0), 0)
        assertEquals("Building a baseline: about 27 more days", Insights.formLabel(one))
        assertEquals(null, Insights.formRatio(one))
        assertEquals("Building a baseline: about 28 more days", Insights.formLabel(emptyList()))
    }

    @Test fun aLongNightPaysBackAShortOne() {
        fun debt(vararg hours: Double) = Insights.sleepStats(hours.mapIndexed { i, h -> Night(i + 1L, 0, 0, h) }, 8.0, today = hours.size.toLong())!!.debtHours
        assertEquals(0.0, debt(7.0, 9.0, 8.0), 1e-9)
        assertEquals(2.0, debt(6.0, 7.0, 9.0), 1e-9)
        assertEquals("nothing banked ahead", 0.0, debt(10.0, 9.0), 1e-9)
    }

    @Test fun sleepDebtAndSpread() {
        val h = 3_600_000L
        val utc = java.time.ZoneId.of("UTC")
        val nights = (0 until 7).map { i ->
            val bed = i * 24 * h + 23 * h + (if (i % 2 == 0) 0 else h) // 23:00 or 00:00
            Night(i + 1L, bed, bed + 7 * h, 7.0)
        }
        val s = Insights.sleepStats(nights, needHours = 8.0, today = 7, zone = utc)!!
        assertEquals(7, s.nights)
        assertEquals(7.0, s.avgHours, 1e-9)
        assertEquals(7.0, s.debtHours, 1e-9)
        assertTrue(s.bedSpreadMin!! in 25.0..35.0) // alternating by an hour, not 23 hours
        assertNull(Insights.sleepStats(emptyList(), 8.0, today = 7))
        // The last 7 days, not the last 7 nights logged: older ones don't fill in for a week off.
        assertEquals(4, Insights.sleepStats(nights, 8.0, today = 10, zone = utc)!!.nights)
        assertNull(Insights.sleepStats(nights, 8.0, today = 20, zone = utc))
    }

    @Test fun plateauNeedsEvidence() {
        val flat = listOf(1L, 8L, 15L, 30L, 37L, 44L).map { it to 140.0 }
        val t = Insights.strengthTrend(flat, 50)!!
        assertTrue(t.plateau)
        val rising = listOf(1L to 130.0, 8L to 131.0, 15L to 132.0, 30L to 136.0, 37L to 138.0, 44L to 140.0)
        assertFalse(Insights.strengthTrend(rising, 50)!!.plateau)
        val sparse = listOf(30L to 140.0, 44L to 140.0)
        assertFalse(Insights.strengthTrend(sparse, 50)!!.plateau)
    }

    @Test fun usualWeekIgnoresAHolidayAndNeedsThreeWeeks() {
        val monday = 20_000L
        fun week(back: Int, load: Double) = (monday - 7 * back) to load
        assertEquals(null, Insights.usualWeek(listOf(week(1, 700.0), week(2, 800.0)), monday))
        assertEquals(750.0, Insights.usualWeek(listOf(week(1, 700.0), week(2, 0.0), week(3, 800.0), week(4, 2_000.0), week(0, 90.0)), monday)!!, 0.01)
    }

    /** Someone who trains three times a week: the drawn line never opens with a spike, however hard day one was. */
    @Test fun theDrawnLineHasNoFalseStart() {
        val loads = (0L until 90L).filter { it % 7 in listOf(0L, 2L, 4L) }.map { it to if (it == 0L) 900.0 else 350.0 }
        val all = Insights.fitnessFatigue(loads, 89)
        val drawn = Insights.settled(all)
        assertTrue(all.first().fitness > 2 * all.last().fitness)
        assertTrue(drawn.all { it.fitness < 1.4 * all.last().fitness })
        assertTrue(Insights.settled(all.take(Insights.BASELINE_DAYS)).isEmpty())
    }
}
