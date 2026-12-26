package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundsTest {
    @Test fun supersetsGoRoundAndRestAtTheEnd() {
        val open = listOf(true, true, true)
        assertEquals(listOf(1, 2, 0), open.indices.map { Rounds.next(open, it) })
        assertEquals(listOf(false, false, true), open.indices.map { Rounds.restsAfter(open, it) })
    }

    @Test fun aFinishedPartnerIsSkipped() {
        // The third has fewer sets and is done: the round, and its rest, now end at the second.
        val open = listOf(true, true, false)
        assertEquals(0, Rounds.next(open, 1))
        assertTrue(Rounds.restsAfter(open, 1))
        assertEquals("only one left: it follows itself", 0, Rounds.next(listOf(true, false), 0))
        assertNull(Rounds.next(listOf(false, false), 1))
    }

    @Test fun eachSideTargets() {
        for (t in listOf("20s/side", "45s/side", "30 s / side", "30s per side", "20s each leg", "30s a side", "30s each", "20s/leg · 10 kg")) assertTrue(t, Rounds.perSide(t))
        for (t in listOf("", "45s", "30-45s", "180s", "20s · side plank", "60s easy")) assertFalse(t, Rounds.perSide(t))
    }
}
