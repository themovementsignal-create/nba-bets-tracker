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

    @Test fun boardShowsAllSixAndAgreesWithTheCall() {
        val i = Readiness.Inputs(lastNightHours = 8.08, typicalHours = 7.5, energy = 4, soreness = 3, form = Insights.Form.HARD, niggles = listOf("Left knee" to 6))
        val b = Readiness.board(i).associateBy { it.part }
        assertEquals("8.1 h", b.getValue(Readiness.Part.SLEEP).value)
        assertEquals(Readiness.Level.GOOD, b.getValue(Readiness.Part.SLEEP).level)
        assertEquals(Readiness.Level.NEUTRAL, b.getValue(Readiness.Part.SORENESS).level)
        assertEquals("Hard", b.getValue(Readiness.Part.LOAD).value)
        assertEquals(Readiness.Level.POOR, b.getValue(Readiness.Part.NIGGLES).level)
        assertNull(b.getValue(Readiness.Part.HRV).level) // not measured, so not coloured
        assertEquals("Steady", Readiness.assess(i)!!.call)
    }

    /** Whatever goes in: something poor on the board exactly when the call isn't "Ready". */
    @Test fun boardNeverContradictsTheCall() {
        val r = java.util.Random(5)
        repeat(3_000) {
            fun <T> maybe(v: T): T? = if (r.nextInt(4) == 0) null else v
            val i = Readiness.Inputs(
                maybe(4 + r.nextDouble() * 5), maybe(6 + r.nextDouble() * 2.5), maybe(r.nextDouble() * 9), maybe(1 + r.nextInt(5)), maybe(1 + r.nextInt(5)),
                maybe(Insights.Form.entries[r.nextInt(4)]), if (r.nextBoolean()) listOf("Left knee" to r.nextInt(11)) else emptyList(),
                maybe(HrvTrend.Status(50.0, 45.0, 56.0, 5, HrvTrend.Level.entries[r.nextInt(3)])),
            )
            val poor = Readiness.board(i).any { it.level == Readiness.Level.POOR }
            Readiness.assess(i)?.let { if (it.call == "Ready") assertEquals("$i", false, poor) else if (poor) assertEquals("$i", true, it.call != "Ready") }
            assertEquals("$i", poor, Readiness.signals(i).any { it.level == Readiness.Level.POOR })
        }
    }
}
