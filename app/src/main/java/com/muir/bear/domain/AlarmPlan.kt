package com.muir.bear.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** The wake-up alarm as you set it: a time of day and the weekdays it rings on (1 = Monday … 7 = Sunday). */
data class AlarmPlan(val time: LocalTime, val days: Set<Int>) {

    /**
     * The first ring strictly after [after]. Worked out from the calendar, not by adding 24 hours,
     * so it stays at the same clock time when the clocks change. Null when no day is picked.
     */
    fun next(after: Long, zone: ZoneId): Long? {
        val from = Instant.ofEpochMilli(after).atZone(zone).toLocalDate()
        return (0L..8L).asSequence()
            .map { from.plusDays(it) }
            .filter { it.dayOfWeek.value in days }
            .map { it.atTime(time).atZone(zone).toInstant().toEpochMilli() }
            .firstOrNull { it > after }
    }

    /** One line of text, for storage that can be read before the phone is unlocked. */
    fun store(): String = "$time|${storeDays(days)}"

    companion object {
        const val EVERY_DAY = "1234567"
        private const val HOUR = 3_600_000L

        fun of(time: String, days: String): AlarmPlan =
            AlarmPlan(runCatching { LocalTime.parse(time) }.getOrDefault(LocalTime.of(6, 30)), parseDays(days))

        fun parse(stored: String?): AlarmPlan? {
            val (time, days) = stored?.split('|')?.takeIf { it.size == 2 } ?: return null
            return runCatching { AlarmPlan(LocalTime.parse(time), parseDays(days)) }.getOrNull()
        }

        fun parseDays(text: String): Set<Int> = text.mapNotNull { it.digitToIntOrNull() }.filter { it in 1..7 }.toSortedSet()
        fun storeDays(days: Set<Int>): String = days.sorted().joinToString("")

        /**
         * Tracking stopped before the alarm: are you up for the day (so today's ring is skipped),
         * or did you only stop tracking (so it must still ring)? Up = at least 3 hours tracked and
         * the alarm less than 3 hours away. When in doubt it rings.
         */
        fun upEarly(bedAt: Long, now: Long, alarmAt: Long): Boolean =
            now - bedAt >= 3 * HOUR && alarmAt - now in 0..3 * HOUR

        /** The ring that belongs to a night starting [now], or null if the next one is after that. */
        fun tonight(next: Long?, now: Long): Long? = next?.takeIf { it - now in 0..18 * HOUR }

        /** "today", "tomorrow" or "on Monday", for "Set for …". */
        fun dayWord(at: Long, now: Long, zone: ZoneId): String {
            val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return when (day) {
                today -> "today"
                today.plusDays(1) -> "tomorrow"
                else -> "on " + DayOfWeek.from(day).getDisplayName(TextStyle.FULL, Locale.ENGLISH)
            }
        }
    }
}
