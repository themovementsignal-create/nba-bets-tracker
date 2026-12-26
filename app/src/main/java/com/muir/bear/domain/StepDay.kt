package com.muir.bear.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Which day newly counted steps belong to. The phone only gives a running total, so steps are the
 * difference between two readings. The nightly one is due at 23:58 but Android may hold it back
 * past midnight while the phone sleeps; without this, the evening's steps went to the wrong day.
 */
object StepDay {
    /** A first reading before this hour is about the day before: hardly any steps are taken after midnight. */
    private const val NIGHT_ENDS = 4

    /** Epoch day for steps counted between [lastAt] (null = unknown) and [now], both in ms. */
    fun of(lastAt: Long?, now: Long, zone: ZoneId): Long {
        val t = Instant.ofEpochMilli(now).atZone(zone)
        val today = t.toLocalDate()
        val lastDay = lastAt?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: return today.toEpochDay()
        return (if (t.hour < NIGHT_ENDS && lastDay.isBefore(today)) today.minusDays(1) else today).toEpochDay()
    }

    /** The next nightly reading after [now]: by the calendar, so clock changes don't shift it. */
    fun nextReading(now: LocalDateTime): LocalDateTime {
        val tonight = LocalDate.from(now).atTime(23, 58)
        return if (tonight.isAfter(now)) tonight else tonight.plusDays(1)
    }
}
