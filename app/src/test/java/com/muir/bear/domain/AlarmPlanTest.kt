package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AlarmPlanTest {
    private val daily = AlarmPlan.of("06:30", AlarmPlan.EVERY_DAY)
    private fun at(local: String, zone: String) = LocalDateTime.parse(local).atZone(ZoneId.of(zone)).toInstant().toEpochMilli()
    private fun next(plan: AlarmPlan, after: String, zone: String = "Europe/London"): String? =
        plan.next(at(after, zone), ZoneId.of(zone))?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.of(zone)).toLocalDateTime().toString() }

    @Test fun laterTodayOrTomorrow() {
        assertEquals("2026-12-28T06:30", next(daily, "2026-12-27T22:15"))
        assertEquals("2026-12-28T06:30", next(daily, "2026-12-28T00:05"))
        // Exactly at the alarm time it's already rung: the next one is tomorrow.
        assertEquals("2026-12-29T06:30", next(daily, "2026-12-28T06:30"))
    }

    @Test fun staysAtTheSameClockTimeWhenTheClocksChange() {
        // Forward and back, both hemispheres. Adding 24 hours rang at 07:30 or 05:30 on these nights.
        assertEquals("2026-03-29T06:30", next(daily, "2026-03-28T22:00", "Europe/London"))
        assertEquals("2026-10-25T06:30", next(daily, "2026-10-24T22:00", "Europe/London"))
        assertEquals("2026-10-04T06:30", next(daily, "2026-10-03T22:00", "Australia/Melbourne"))
        assertEquals("2026-04-05T06:30", next(daily, "2026-04-04T22:00", "Australia/Melbourne"))
        assertEquals("2026-11-01T06:30", next(daily, "2026-10-31T22:00", "America/New_York"))
        // A time that doesn't exist that night (02:30 while clocks jump 02:00 to 03:00) still rings.
        assertEquals("2026-03-08T03:30", next(AlarmPlan.of("02:30", "1234567"), "2026-03-07T22:00", "America/New_York"))
    }

    @Test fun onlyOnPickedDays() {
        val weekdays = AlarmPlan.of("06:30", "12345")
        assertEquals("2026-12-28T06:30", next(weekdays, "2026-12-25T07:00")) // Friday morning → Monday
        assertEquals("2027-01-01T06:30", next(AlarmPlan.of("06:30", "5"), "2026-12-25T06:30")) // a week later
        assertNull(next(AlarmPlan.of("06:30", ""), "2026-12-25T07:00"))
    }

    @Test fun storedAndReadBack() {
        assertEquals("06:30|1234567", daily.store())
        assertEquals(daily, AlarmPlan.parse(daily.store()))
        assertEquals(AlarmPlan(LocalTime.of(5, 5), emptySet()), AlarmPlan.parse("05:05|"))
        assertNull(AlarmPlan.parse(null))
        assertNull(AlarmPlan.parse("rubbish"))
        // An unreadable time falls back to 06:30 rather than to no alarm.
        assertEquals(LocalTime.of(6, 30), AlarmPlan.of("x", "1").time)
    }

    @Test fun stoppingTrackingOnlySkipsTheAlarmWhenYoureUp() {
        val h = 3_600_000L
        val bed = 0L
        assertTrue(AlarmPlan.upEarly(bed, now = 7 * h, alarmAt = 7 * h + h / 2))
        assertFalse("tapped stop soon after lying down", AlarmPlan.upEarly(bed, now = h, alarmAt = 3 * h))
        assertFalse("couldn't sleep, stopped at 1 am", AlarmPlan.upEarly(bed, now = 3 * h, alarmAt = 8 * h))
        assertFalse("tomorrow's alarm", AlarmPlan.upEarly(bed, now = 8 * h, alarmAt = 30 * h))
    }

    @Test fun tonightAndDayWords() {
        val zone = ZoneId.of("Europe/London")
        val now = at("2026-12-26T22:00", "Europe/London")
        val next = daily.next(now, zone)!!
        assertEquals(next, AlarmPlan.tonight(next, now))
        assertNull(AlarmPlan.tonight(at("2026-12-28T06:30", "Europe/London"), now))
        assertNull(AlarmPlan.tonight(null, now))
        assertEquals("tomorrow", AlarmPlan.dayWord(next, now, zone))
        assertEquals("today", AlarmPlan.dayWord(now + 60_000, now, zone))
        assertEquals("on Monday", AlarmPlan.dayWord(at("2026-12-28T06:30", "Europe/London"), now, zone))
    }
}
