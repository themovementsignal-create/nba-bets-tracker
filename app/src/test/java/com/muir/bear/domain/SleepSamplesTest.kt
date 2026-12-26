package com.muir.bear.domain

import com.muir.bear.data.SleepSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepSamplesTest {
    private val start = 1_790_000_100_000L
    private val night = List(480) { SleepSample(id = it + 1L, sleepId = 7, at = start + it * 60_000L, movement = if (it == 200) 500f else 0f, noiseDb = 30f + it % 5, snoreSec = if (it in 60..89) 20 else 0) }

    @Test fun fiveMinuteRowsKeepTheTotals() {
        val thin = SleepSamples.thin(night)
        assertTrue(thin.size in 96..97)
        assertEquals(night.sumOf { it.snoreSec }, thin.sumOf { it.snoreSec })
        assertEquals(34f, thin.maxOf { it.noiseDb }, 0f)
        assertEquals(500f, thin.sumOf { it.movement.toDouble() * 5 }.toFloat(), 0.5f)
        assertTrue(thin.all { it.sleepId == 7L && it.id == 0L })
        assertEquals(night.first().at, thin.first().at)
        assertEquals(thin.sortedBy { it.at }, thin)
    }

    @Test fun onlyDoneOnce() {
        assertTrue(SleepSamples.isDetailed(night.size, 480))
        assertFalse(SleepSamples.isDetailed(SleepSamples.thin(night).size, 480))
        // Tracking that stopped halfway still counts as detailed.
        assertTrue(SleepSamples.isDetailed(240, 480))
        assertFalse(SleepSamples.isDetailed(0, 480))
    }

    @Test fun rowLength() {
        assertEquals(1, SleepSamples.stepMin(night.map { it.at }))
        assertEquals(5, SleepSamples.stepMin(SleepSamples.thin(night).map { it.at }))
        assertEquals(1, SleepSamples.stepMin(listOf(start)))
    }
}
