package com.muir.bear.domain

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Made-up fingertip recordings whose true HRV is known, for testing the pulse reader. */
object FakePulse {
    /**
     * Resting pulse at 30 fps with breathing in the heart rate, a second bump on each beat, and [knocks] small finger movements;
     * [beat] is the seconds between beats. Returns times, brightness and the true RMSSD.
     */
    fun resting(rmssd: Double, knocks: Int, seed: Int, beat: Double = 0.93): Triple<DoubleArray, DoubleArray, Double> {
        val rnd = Random(seed)
        fun gauss(x: Double, s: Double) = exp(-(x * x) / (2 * s * s))
        fun normal() = sqrt(-2 * ln(1 - rnd.nextDouble())) * sin(2 * PI * rnd.nextDouble())
        val shape = List((70 / beat).toInt()) { sin(2 * PI * 0.22 * beat * it + seed) + 0.35 * normal() }
        val raw = sqrt((1 until shape.size).sumOf { (shape[it] - shape[it - 1]).let { d -> d * d } } / (shape.size - 1))
        val beats = shape.runningFold(0.3) { t, x -> t + beat + x * rmssd / 1000 / raw }.filter { it < 61 }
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
}
