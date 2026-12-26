package com.muir.bear.domain

import com.muir.bear.data.SleepSample

/**
 * Keeps very old nights small, so the data stays within Android's 25 MB cloud backup for good. A
 * tracked night is about 480 rows (one a minute); beyond the most recent [KEEP_DETAILED] nights
 * they're merged into 5-minute ones. The night's totals were already worked out from the full
 * detail. A year is kept because that detail is what a better sleep measure is worked out from.
 */
object SleepSamples {
    const val KEEP_DETAILED = 365
    private const val STEP_MIN = 5
    private const val MIN = 60_000L

    /** True while a night of [nightMinutes] still has its minute-by-minute rows. */
    fun isDetailed(rows: Int, nightMinutes: Long): Boolean = rows > 12 && rows > nightMinutes / 3

    fun thin(rows: List<SleepSample>): List<SleepSample> = rows.sortedBy { it.at }
        .groupBy { it.at / (STEP_MIN * MIN) }
        .map { (_, g) ->
            g.first().copy(
                id = 0,
                movement = g.map { it.movement }.average().toFloat(),
                noiseDb = g.maxOf { it.noiseDb },
                snoreSec = g.sumOf { it.snoreSec },
            )
        }

    /** Minutes each row covers (1, or 5 once thinned), from the usual gap between rows. */
    fun stepMin(times: List<Long>): Int {
        val gaps = times.sorted().zipWithNext { a, b -> b - a }.sorted()
        if (gaps.isEmpty()) return 1
        return if (gaps[gaps.size / 2] >= 3 * MIN) STEP_MIN else 1
    }
}
