package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReadinessTest {
    @Test fun needsTwoSignals() {
        assertNull(Readiness.assess(Readiness.Inputs(energy = 4)))
    }

    @Test fun readyWhenAllGood() {
        val r = Readiness.assess(Readiness.Inputs(lastNightHours = 8.0, typicalHours = 7.5, energy = 4, soreness = 1))!!
        assertEquals("Ready", r.call)
    }

    @Test fun goEasyWithTwoPoorSignals() {
        val r = Readiness.assess(Readiness.Inputs(lastNightHours = 5.5, typicalHours = 7.5, energy = 2, soreness = 2))!!
        assertEquals("Go easy", r.call)
        assertEquals(Readiness.Level.POOR, r.signals.first().level) // reasons that matter come first
    }

    @Test fun oneNiggleMakesItSteady() {
        val r = Readiness.assess(Readiness.Inputs(energy = 4, soreness = 1, niggles = listOf("Left knee" to 6)))!!
        assertEquals("Steady", r.call)
    }

    @Test fun hrvCountsByTheWeek() {
        fun status(level: HrvTrend.Level) = HrvTrend.Status(50.0, 45.0, 56.0, 5, level)
        assertEquals(Readiness.Level.POOR, Readiness.hrvSignal(status(HrvTrend.Level.LOW)).level)
        assertEquals("Steady", Readiness.assess(Readiness.Inputs(energy = 4, hrv = status(HrvTrend.Level.LOW)))!!.call)
        assertEquals("Ready", Readiness.assess(Readiness.Inputs(energy = 4, hrv = status(HrvTrend.Level.NORMAL)))!!.call)
    }
}
