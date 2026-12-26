package com.muir.bear.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoundsTest {
    @Test fun eachSideTargets() {
        for (t in listOf("20s/side", "45s/side", "30 s / side", "30s per side", "20s each leg", "30s a side", "30s each", "20s/leg · 10 kg")) assertTrue(t, Rounds.perSide(t))
        for (t in listOf("", "45s", "30-45s", "180s", "20s · side plank", "60s easy")) assertFalse(t, Rounds.perSide(t))
    }
}
