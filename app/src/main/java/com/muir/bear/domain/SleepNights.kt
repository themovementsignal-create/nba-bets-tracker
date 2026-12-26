package com.muir.bear.domain

import com.muir.bear.data.Sleep
import java.time.Instant
import java.time.ZoneId

/**
 * One night as the rest of the app sees it: everything slept that ended on [day] (epoch day), so
 * getting up and going back to bed isn't two short nights. [bedAt] and [wakeAt] are the longest
 * stretch's; [hours] is time asleep over all of them.
 */
data class Night(val day: Long, val bedAt: Long, val wakeAt: Long, val hours: Double, val quality: Int? = null)

object SleepNights {
    /** Minutes asleep: time in bed less the awake time measured (a night typed in is all sleep). Null while it's still open. */
    fun asleepMin(s: Sleep): Long? {
        val wake = s.wakeAt ?: return null
        return ((wake - s.bedAt) / 60_000 - (if (s.tracked) s.awakeMin ?: 0 else 0)).coerceAtLeast(0)
    }

    /** Finished nights, newest first. Days with under an hour are naps, tests or mistakes. */
    fun of(sleeps: List<Sleep>, zone: ZoneId): List<Night> = sleeps
        .mapNotNull { s -> asleepMin(s)?.let { s to it } }
        .groupBy { (s, _) -> Instant.ofEpochMilli(s.wakeAt!!).atZone(zone).toLocalDate().toEpochDay() }
        .mapNotNull { (day, parts) ->
            val main = parts.maxBy { it.second }.first
            val hours = parts.sumOf { it.second } / 60.0
            if (hours < 1.0) null else Night(day, main.bedAt, main.wakeAt!!, hours, main.quality)
        }
        .sortedByDescending { it.day }
}
