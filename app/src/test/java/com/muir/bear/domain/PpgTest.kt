package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class PpgTest {
    /**
     * Synthetic fingertip signal at 30 fps: each beat is a dip in brightness, plus slow drift
     * (breathing, exposure) and noise. RR intervals alternate around [meanRr] so the true RMSSD is known.
     */
    private fun synth(meanRr: Double, swing: Double, seconds: Double, noise: Double, seed: Int = 1): Triple<DoubleArray, DoubleArray, Double> {
        val rnd = Random(seed)
        val beats = mutableListOf<Double>()
        var tb = 0.5
        var k = 0
        val rrs = mutableListOf<Double>()
        while (tb < seconds) {
            beats += tb
            val rr = meanRr + if (k % 2 == 0) swing else -swing
            rrs += rr
            tb += rr / 1000
            k++
        }
        val n = (seconds * 30).toInt()
        val t = DoubleArray(n) { it / 30.0 }
        val v = DoubleArray(n) { i ->
            val x = t[i]
            var s = 180.0 + 4 * sin(2 * PI * 0.25 * x) // drift
            for (b in beats) {
                val d = x - b
                if (d > -0.3 && d < 0.6) s -= 3.0 * exp(-(d * d) / (2 * 0.06 * 0.06))
            }
            s + noise * (rnd.nextDouble() - 0.5)
        }
        // RMSSD of the RR series actually used (consecutive differences).
        val diffs = (1 until rrs.size - 1).map { rrs[it] - rrs[it - 1] }
        val rmssd = sqrt(diffs.sumOf { it * it } / diffs.size)
        return Triple(t, v, rmssd)
    }

    @Test fun recoversHeartRateAndRmssd() {
        val (t, v, trueRmssd) = synth(meanRr = 1000.0, swing = 25.0, seconds = 120.0, noise = 0.4)
        val r = Ppg.analyze(t, v)!!
        assertEquals(60.0, r.heartRate, 2.0)
        assertEquals(trueRmssd, r.rmssdMs, 15.0) // 30 fps limits timing; interpolation keeps it close
        assertEquals(Ppg.Quality.GOOD, r.quality)
        assertTrue(r.beats in 115..122)
    }

    /** Resting pulse at 30 fps with breathing in the heart rate, a second bump on each beat, and [knocks] small finger movements. */
    private fun resting(rmssd: Double, knocks: Int, seed: Int): Triple<DoubleArray, DoubleArray, Double> {
        val rnd = Random(seed)
        fun gauss(x: Double, s: Double) = exp(-(x * x) / (2 * s * s))
        fun normal() = sqrt(-2 * kotlin.math.ln(1 - rnd.nextDouble())) * sin(2 * PI * rnd.nextDouble())
        val shape = List(75) { sin(2 * PI * 0.22 * 0.93 * it + seed) + 0.35 * normal() }
        val raw = sqrt((1 until shape.size).sumOf { (shape[it] - shape[it - 1]).let { d -> d * d } } / (shape.size - 1))
        val beats = shape.runningFold(0.3) { t, x -> t + 0.93 + x * rmssd / 1000 / raw }.filter { it < 61 }
        val rr = beats.filter { it < 60 }.zipWithNext { a, b -> (b - a) * 1000 }
        val hits = List(knocks) { Triple(3 + 54 * rnd.nextDouble(), (if (rnd.nextBoolean()) 1 else -1) * (0.6 + 1.4 * rnd.nextDouble()), 0.08 + 0.2 * rnd.nextDouble()) }
        val t = DoubleArray(1800) { it / 30.0 }
        val v = DoubleArray(1800) { i ->
            val x = t[i]
            var s = 0.5 * sin(2 * PI * 0.23 * x) + 0.04 * normal()
            for (b in beats) if (x - b in -0.3..1.0) s += gauss(x - b - 0.17, 0.075) + 0.38 * gauss(x - b - 0.42, 0.11)
            for ((at, size, width) in hits) s += size * gauss(x - at, width)
            180 - 3 * s
        }
        return Triple(t, v, sqrt(rr.zipWithNext { a, b -> (b - a) * (b - a) }.average()))
    }

    /** Typical and worst-in-ten error of RMSSD over 60 recordings, as a share of the true value. */
    private fun errors(rmssd: Double, knocks: Int): Pair<Double, Double> {
        val e = (1..60).mapNotNull { seed ->
            val (t, v, truth) = resting(rmssd, knocks, seed)
            Ppg.analyze(t, v)?.takeIf { it.quality != Ppg.Quality.POOR }?.let { kotlin.math.abs(it.rmssdMs / truth - 1) }
        }.sorted()
        assertTrue("only ${e.size} readings", e.size >= 45)
        return e[e.size / 2] to e[e.size * 9 / 10]
    }

    @Test fun rmssdIsRightOnAStillFinger() {
        for (truth in listOf(25.0, 45.0, 70.0)) {
            val (typical, worst) = errors(truth, knocks = 0)
            assertTrue("$truth ms: $typical, $worst", typical < 0.10 && worst < 0.20)
        }
    }

    @Test fun smallMovementsBarelyInflateRmssd() {
        // Five knocks a minute. Low values suffer most: noise adds, and there's less to add it to.
        for ((truth, limit) in listOf(25.0 to 0.36, 45.0 to 0.16, 70.0 to 0.09)) {
            val (typical, worst) = errors(truth, knocks = 5)
            assertTrue("$truth ms: $typical, $worst", typical < limit / 2 && worst < limit)
        }
    }

    @Test fun fasterHeart() {
        val (t, v, _) = synth(meanRr = 700.0, swing = 10.0, seconds = 60.0, noise = 0.4, seed = 3)
        assertEquals(60_000.0 / 700, Ppg.analyze(t, v)!!.heartRate, 3.0)
    }

    @Test fun noiseOnlyIsRejectedOrPoor() {
        val rnd = Random(7)
        val t = DoubleArray(1800) { it / 30.0 }
        val v = DoubleArray(1800) { 180 + 3 * (rnd.nextDouble() - 0.5) }
        val r = Ppg.analyze(t, v)
        assertTrue(r == null || r.quality == Ppg.Quality.POOR)
    }

    @Test fun tooShort() {
        assertNull(Ppg.analyze(DoubleArray(10) { it.toDouble() }, DoubleArray(10)))
    }

    private fun slice(t: DoubleArray, v: DoubleArray, from: Double, to: Double): Pair<DoubleArray, DoubleArray> {
        val idx = t.indices.filter { t[it] >= from && t[it] < to }
        return DoubleArray(idx.size) { t[idx[it]] } to DoubleArray(idx.size) { v[idx[it]] }
    }

    @Test fun fingerSlipGapIsNotABeat() {
        val (t, v, _) = synth(meanRr = 1000.0, swing = 25.0, seconds = 70.0, noise = 0.4, seed = 5)
        // Finger off from 30 s to 37 s: two stretches.
        val r = Ppg.analyzeSegments(listOf(slice(t, v, 0.0, 30.0), slice(t, v, 37.0, 70.0)))!!
        assertEquals(60.0, r.heartRate, 2.0)
        assertEquals(Ppg.Quality.GOOD, r.quality)
    }

    @Test fun messyStartIsRescued() {
        val (t, v, _) = synth(meanRr = 1000.0, swing = 25.0, seconds = 70.0, noise = 0.4, seed = 9)
        val rnd = Random(11)
        // First 22 s: finger moving about, no usable pulse.
        for (i in t.indices) if (t[i] < 22) v[i] = 180 + 12 * (rnd.nextDouble() - 0.5)
        val r = Ppg.analyzeSegments(listOf(t to v))!!
        assertTrue(r.quality != Ppg.Quality.POOR)
        assertEquals(60.0, r.heartRate, 2.0)
    }

    @Test fun liveSignal() {
        val (t, v, _) = synth(meanRr = 800.0, swing = 10.0, seconds = 8.0, noise = 0.4, seed = 2)
        val live = Ppg.live(t, v)
        assertEquals(Ppg.Signal.GOOD, live.signal)
        assertEquals(75.0, live.heartRate!!, 3.0)
        val rnd = Random(4)
        val flat = DoubleArray(t.size) { 180 + 0.2 * (rnd.nextDouble() - 0.5) }
        assertTrue(Ppg.live(t, flat).signal != Ppg.Signal.GOOD)
    }
}
