package com.muir.bear.domain

import com.muir.bear.domain.TrainingLoad.Session
import org.junit.Assert.assertEquals
import org.junit.Test

class TrainingLoadTest {
    private val min = 60_000L

    @Test fun aForgottenFinishDoesntCount() {
        assertEquals(47, TrainingLoad.minutes(0, 47 * min, 46 * min))
        assertEquals("a stretch after the last set is still training", 40, TrainingLoad.minutes(0, 40 * min, 22 * min))
        assertEquals("finished four hours late", 23, TrainingLoad.minutes(0, 243 * min, 23 * min))
        assertEquals("no set times (imported)", 243, TrainingLoad.minutes(0, 243 * min, null))
        assertEquals("a set edited afterwards", 50, TrainingLoad.minutes(0, 50 * min, 900 * min))
    }

    @Test fun unratedSessionsGetYourUsualRating() {
        val load = TrainingLoad.daily(
            listOf(Session(1, 60, null), Session(2, 50, 8), Session(4, 50, 6), Session(5, 40, null), Session(7, 50, 7), Session(9, 40, null)),
        )
        // Days 1 and 5 come before three ratings; day 9 gets the median of 8, 6 and 7.
        assertEquals(listOf(2L to 400.0, 4L to 300.0, 7L to 350.0, 9L to 280.0), load)
        assertEquals(emptyList<Pair<Long, Double>>(), TrainingLoad.daily(listOf(Session(1, 60, null))))
    }
}
