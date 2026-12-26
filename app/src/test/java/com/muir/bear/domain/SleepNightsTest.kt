package com.muir.bear.domain

import com.muir.bear.data.Sleep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SleepNightsTest {
    private val zone = ZoneId.of("Australia/Sydney")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()
    private fun day(s: String) = LocalDate.parse(s).toEpochDay()

    @Test fun hoursAreTimeAsleepNotTimeInBed() {
        val tracked = Sleep(bedAt = at("2026-12-01T21:00"), wakeAt = at("2026-12-02T06:00"), tracked = true, awakeMin = 30, quality = 4)
        assertEquals(510L, SleepNights.asleepMin(tracked))
        // Typed in as "hours slept": taken as given.
        assertEquals(540L, SleepNights.asleepMin(tracked.copy(tracked = false)))
        assertNull(SleepNights.asleepMin(tracked.copy(wakeAt = null)))
        assertEquals(Night(day("2026-12-02"), tracked.bedAt, tracked.wakeAt!!, 8.5, 4), SleepNights.of(listOf(tracked), zone).single())
    }

    @Test fun aBrokenNightIsOneNight() {
        val nights = SleepNights.of(
            listOf(
                Sleep(bedAt = at("2026-12-01T21:00"), wakeAt = at("2026-12-02T02:00")),
                Sleep(bedAt = at("2026-12-02T03:00"), wakeAt = at("2026-12-02T06:00")),
                Sleep(bedAt = at("2026-12-02T22:00"), wakeAt = at("2026-12-03T05:00")),
                Sleep(bedAt = at("2026-12-04T22:00"), wakeAt = at("2026-12-04T22:01")), // a test
                Sleep(bedAt = at("2026-12-05T22:00"), wakeAt = null), // still asleep
            ),
            zone,
        )
        assertEquals(listOf(day("2026-12-03") to 7.0, day("2026-12-02") to 8.0), nights.map { it.day to it.hours })
        assertEquals("bed and wake times are the main stretch's", at("2026-12-01T21:00"), nights[1].bedAt)
        // Two short stretches used to count as two bad nights and an 8 hour debt.
        assertTrue(Insights.sleepStats(nights, 8.0, day("2026-12-03"), zone = zone)!!.debtHours == 1.0)
    }
}
