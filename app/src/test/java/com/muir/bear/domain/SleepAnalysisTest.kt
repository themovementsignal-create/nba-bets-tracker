package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepAnalysisTest {
    // Levels as they were on real nights: 0 asleep, a hum of about 10 (or 0.3) from early morning,
    // and real movements that jump about.
    private val still = 0f
    private fun moving(n: Int) = List(n) { listOf(210f, 24f, 640f, 75f, 1300f, 18f, 330f, 52f)[it % 8] }
    private fun hum(n: Int, level: Float = 10f) = List(n) { level * (1 + 0.1f * (it % 3)) }

    @Test fun aCalmNight() {
        val m = moving(12) + List(400) { still } + moving(1) + List(60) { still } + moving(7)
        val s = SleepAnalysis.summarise(m, List(m.size) { 0 })
        assertEquals(480, s.minutes)
        assertEquals(12, s.settledAfter)
        assertEquals(19, s.awake)
        assertEquals(1, s.restless)
    }

    @Test fun aRestlessNightReallyIsWorse() {
        // The old score gave both of these the same number.
        val calm = moving(5) + List(470) { still } + moving(5)
        val rough = moving(60) + List(120) { still } + moving(45) + List(150) { still } + moving(30) + List(60) { still } + moving(15)
        assertEquals(calm.size, rough.size)
        assertEquals(10, SleepAnalysis.summarise(calm, emptyList()).awake)
        val r = SleepAnalysis.summarise(rough, emptyList())
        assertEquals(60, r.settledAfter)
        assertEquals(150, r.awake)
    }

    @Test fun aSteadyHumIsNotYou() {
        for (level in listOf(0.3f, 10f, 40f)) {
            val m = moving(5) + List(395) { still } + hum(75, level) + moving(5)
            assertEquals("hum at $level", 10, SleepAnalysis.summarise(m, emptyList()).awake)
        }
        // A movement on top of the hum still counts.
        val m = List(100) { still } + hum(30) + listOf(300f) + hum(30)
        assertEquals(listOf(130), SleepAnalysis.moved(m).withIndex().filter { it.value }.map { it.index })
    }

    @Test fun smartWakeWaitsForYouToStir() {
        assertFalse(SleepAnalysis.isStirring(List(400) { still }))
        // The hum used to ring the alarm at the start of the window every morning.
        assertFalse(SleepAnalysis.isStirring(List(360) { still } + hum(60)))
        assertFalse(SleepAnalysis.isStirring(List(360) { still } + hum(60, 0.4f)))
        assertTrue(SleepAnalysis.isStirring(List(360) { still } + hum(60) + listOf(180f)))
        assertTrue(SleepAnalysis.isStirring(List(400) { still } + listOf(55f, 0f, 0f)))
        assertFalse(SleepAnalysis.isStirring(List(400) { still } + listOf(55f, 0f, 0f, 0f)))
        assertFalse("too little data", SleepAnalysis.isStirring(moving(20)))
    }

    @Test fun neverSettledIsAllAwake() {
        assertEquals(90, SleepAnalysis.summarise(moving(90), emptyList()).awake)
        assertEquals(0, SleepAnalysis.summarise(emptyList(), emptyList()).awake)
    }

    @Test fun snoringMinutes() {
        val s = SleepAnalysis.summarise(List(480) { still }, List(480) { if (it in 100..159) 30 else 0 })
        assertEquals(30, s.snoreMin)
    }
}
