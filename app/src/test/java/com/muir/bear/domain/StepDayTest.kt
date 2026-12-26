package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class StepDayTest {
    private val zone = ZoneId.of("Australia/Sydney")
    private val day = LocalDate.of(2026, 3, 10)
    private fun ms(d: LocalDate, h: Int, m: Int) = d.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun aLateNightlyReadingCountsForTheDayBefore() {
        assertEquals(day.toEpochDay(), StepDay.of(ms(day, 18, 0), ms(day, 23, 58), zone))
        assertEquals(day.toEpochDay(), StepDay.of(ms(day, 18, 0), ms(day.plusDays(1), 0, 12), zone))
    }

    @Test fun afterThatItsTheNewDay() {
        val next = day.plusDays(1)
        assertEquals(next.toEpochDay(), StepDay.of(ms(next, 0, 12), ms(next, 0, 40), zone))
        assertEquals(next.toEpochDay(), StepDay.of(ms(day, 23, 58), ms(next, 7, 0), zone))
        assertEquals("nothing known about the last reading", next.toEpochDay(), StepDay.of(null, ms(next, 0, 12), zone))
    }

    @Test fun nextReadingIsAlways2358() {
        assertEquals(day.atTime(23, 58), StepDay.nextReading(day.atTime(9, 0)))
        assertEquals(day.plusDays(1).atTime(23, 58), StepDay.nextReading(day.atTime(23, 58)))
        assertEquals(LocalDateTime.of(2026, 4, 5, 23, 58), StepDay.nextReading(LocalDateTime.of(2026, 4, 5, 0, 10))) // clocks go back
    }
}
