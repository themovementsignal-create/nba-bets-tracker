package com.muir.bear.domain

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** The sums behind the charts: which clean numbers to draw lines at, and how to write them. */
object ChartScale {
    /** About three round values between [lo] and [hi] (45, 50, 55), never fewer than two or more than five. */
    fun ticks(lo: Double, hi: Double): List<Double> {
        if (hi <= lo) return listOf(lo)
        val unit = 10.0.pow(floor(log10(hi - lo)))
        return listOf(5.0, 2.0, 1.0, 0.5, 0.2).map { m ->
            val step = m * unit
            val first = ceil(lo / step - 1e-6).toLong()
            val last = floor(hi / step + 1e-6).toLong()
            (first..last).map { it * step }
        }.minBy { if (it.size < 2) 99 else abs(it.size - 3) }
    }

    /** Whether a goal at [goal] can share a chart with values from [lo] to [hi] and still leave them a third of the height. */
    fun worthShowing(lo: Float, hi: Float, goal: Float): Boolean = maxOf(hi, goal) - minOf(lo, goal) <= 3 * maxOf(hi - lo, abs(hi) * 0.01f)

    /** A tick as text, with only the decimals the whole set needs: "50", "7.5", "10,000". */
    fun label(v: Double, all: List<Double>): String {
        val decimals = (0..2).firstOrNull { d -> all.all { abs(it * 10.0.pow(d) - Math.round(it * 10.0.pow(d))) < 1e-4 } } ?: 2
        return "%,.${decimals}f".format(v)
    }
}
