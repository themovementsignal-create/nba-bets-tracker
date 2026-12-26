package com.muir.bear.domain

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * What HRV says about recovery: this week's average against your own normal range, never one
 * morning on its own. Single readings swing far too much to act on (in real use, one morning said
 * nothing about the next), while averages of three or more a week track training well (Plews et
 * al. 2014). As in the HRV-guided training studies, everything is on ln(RMSSD), and "normal" is your
 * average ± half a standard deviation.
 */
object HrvTrend {
    data class Reading(val day: Long, val rmssdMs: Double, val unclearPct: Double = 0.0, val hour: Int = 6)

    enum class Level { LOW, NORMAL, HIGH }

    /** All in ms. [mornings] = days averaged for [week]. */
    data class Status(val week: Double, val low: Double, val high: Double, val mornings: Int, val level: Level)

    const val WEEK_MIN = 3
    const val BASELINE_MIN = 14
    private const val BASELINE_DAYS = 60

    /** Above this share of unclear beats a reading runs high, so it's shown but not used. */
    const val MAX_UNCLEAR = 10.0

    /** One ln value per day from usable morning readings (several on a day are averaged). */
    fun daily(readings: List<Reading>): Map<Long, Double> = readings
        .filter { it.rmssdMs > 0 && it.hour < 12 && it.unclearPct <= MAX_UNCLEAR }
        .groupBy { it.day }.mapValues { (_, rs) -> rs.map { ln(it.rmssdMs) }.average() }

    /** Average in ms over the usable mornings among [readings], or null when there are none. */
    fun average(readings: List<Reading>): Double? = daily(readings).values.takeIf { it.isNotEmpty() }?.let { exp(it.average()) }

    /** Null until there are [WEEK_MIN] mornings in the last 7 days and [BASELINE_MIN] in the last 60. */
    fun status(readings: List<Reading>, today: Long): Status? {
        val days = daily(readings)
        val week = days.filterKeys { it in (today - 6)..today }.values
        val base = days.filterKeys { it in (today - BASELINE_DAYS + 1)..today }.values
        if (week.size < WEEK_MIN || base.size < BASELINE_MIN) return null
        val mean = base.average()
        val sd = sqrt(base.sumOf { (it - mean) * (it - mean) } / (base.size - 1)).coerceAtLeast(0.05)
        val w = week.average()
        val level = if (w < mean - sd / 2) Level.LOW else if (w > mean + sd / 2) Level.HIGH else Level.NORMAL
        return Status(exp(w), exp(mean - sd / 2), exp(mean + sd / 2), week.size, level)
    }

    /** How many more mornings until [status] can say something, for the screen. */
    fun morningsNeeded(readings: List<Reading>, today: Long): Int {
        val days = daily(readings).keys
        return maxOf(
            WEEK_MIN - days.count { it in (today - 6)..today },
            BASELINE_MIN - days.count { it in (today - BASELINE_DAYS + 1)..today },
            0,
        )
    }
}
