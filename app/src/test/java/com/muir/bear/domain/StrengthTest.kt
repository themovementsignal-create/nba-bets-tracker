package com.muir.bear.domain

import com.muir.bear.domain.Strength.Lift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StrengthTest {
    @Test fun workedByHand() {
        // 60 × 8 @ 8: 2 left, so a 10-rep max: 60 × (1 + 10/30) = 80.
        assertEquals(80.0, Strength.e1rm(60.0, 8, 8.0), 1e-9)
        // Nothing left: 100 × (1 + 5/30).
        assertEquals(116.6667, Strength.e1rm(100.0, 5, 10.0), 1e-3)
        assertEquals(100.0, Strength.e1rm(100.0, 1, 10.0), 1e-9)
        // A single with two left is a triple: 100 × 1.1.
        assertEquals(110.0, Strength.e1rm(100.0, 1, 8.0), 1e-9)
        assertEquals(0.0, Strength.e1rm(0.0, 5, 8.0), 1e-9)
        assertEquals(0.0, Strength.e1rm(100.0, 0), 1e-9)
    }

    @Test fun ratedAndUnratedAgreeWhenNothingWasLeft() {
        for (reps in 1..15) assertEquals(Strength.e1rm(80.0, reps), Strength.e1rm(80.0, reps, 10.0), 1e-9)
        assertEquals("a rating under 6 is too vague to use", Strength.e1rm(80.0, 8), Strength.e1rm(80.0, 8, 4.0), 1e-9)
    }

    @Test fun veryHighRepsDontInflateTheEstimate() {
        assertEquals(120.0 * 1.5, Strength.e1rm(120.0, 20), 1e-9) // was 200
        assertEquals(Strength.e1rm(50.0, 15), Strength.e1rm(50.0, 30), 1e-9)
        assertTrue(Strength.e1rm(50.0, 12) < Strength.e1rm(50.0, 13))
    }

    @Test fun suggestedLoadUndoesTheEstimate() {
        // The same set asked for again comes back as the same weight.
        assertEquals(60.0, Strength.suggestedLoad(Strength.e1rm(60.0, 8, 8.0), 8, 8.0)!!, 1e-9)
        // e1RM 140, 5 @ 8 = a 7-rep max: 140 / 1.2333 = 113.5 -> 112.5
        assertEquals(112.5, Strength.suggestedLoad(140.0, 5, 8.0)!!, 1e-9)
        assertEquals(114.0, Strength.suggestedLoad(140.0, 5, 8.0, step = 2.0)!!, 1e-9)
        assertNull(Strength.suggestedLoad(140.0, 20, 8.0))
    }

    @Test fun startingToRateSetsIsNotAGain() {
        val before = listOf(1 to listOf(Lift(60.0, 8, null)), 2 to listOf(Lift(60.0, 8, null)))
        // One rated session so far: everything on reps alone, so the same set reads the same.
        val one = Strength.perSession(before + (3 to listOf(Lift(60.0, 8, 8.0))))
        assertEquals(listOf(1, 2, 3), one.map { it.first })
        assertEquals(1, one.map { it.second }.distinct().size)
        // Two: ratings are used, and the sessions without any drop out.
        val two = Strength.perSession(before + (3 to listOf(Lift(60.0, 8, 8.0))) + (4 to listOf(Lift(60.0, 8, 7.0), Lift(40.0, 8, null))))
        assertEquals(listOf(3 to 80.0, 4 to 82.0), two.map { it.first to Math.round(it.second).toDouble() })
        assertEquals(emptyList<Pair<Int, Double>>(), Strength.perSession(listOf(1 to emptyList<Lift>())))
    }
}
