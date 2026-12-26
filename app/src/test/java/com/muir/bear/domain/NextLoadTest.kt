package com.muir.bear.domain

import com.muir.bear.data.SetKind
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.Strength.Lift
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextLoadTest {
    @Test fun beforeTheFirstSetItComesFromYourLastRatedSession() {
        // 79 kg 1RM, 6 reps with 2 left: 79 / (1 + 8/30) = 62.4.
        assertEquals(NextLoad.Advice(62.5, 6, fromToday = false, direction = 0), NextLoad.advise(79.0, emptyList(), 6, 62.5))
        assertEquals(1, NextLoad.advise(79.0, emptyList(), 6, 60.0)!!.direction)
        assertEquals(-1, NextLoad.advise(79.0, emptyList(), 6, 70.0)!!.direction)
        assertEquals("nothing in the box: no arrow", 0, NextLoad.advise(79.0, emptyList(), 6, null)!!.direction)
        assertNull(NextLoad.advise(null, emptyList(), 6, 60.0))
        assertNull(NextLoad.advise(79.0, emptyList(), null, 60.0))
    }

    @Test fun onceASetIsRatedItFollowsToday() {
        fun after(rpe: Double?) = NextLoad.advise(79.0, listOf(Lift(60.0, 8, null), Lift(62.5, 8, rpe)), 6, 62.5)!!
        assertEquals(listOf(70.0, 67.5, 65.0, 65.0, 62.5), listOf(6.0, 7.0, 8.0, 9.0, 10.0).map { after(it).kg })
        assertEquals("an unrated set says nothing about how it felt", NextLoad.Advice(62.5, 6, false, 0), after(null))
        // The latest rated set wins, even when an earlier one was easier.
        assertEquals(62.5, NextLoad.advise(79.0, listOf(Lift(62.5, 8, 6.0), Lift(62.5, 8, 10.0)), 6, 62.5)!!.kg, 0.0)
    }

    @Test fun aTiredSetDoesNotLowerYour1Rm() {
        assertEquals(NextLoad.OneRm(79, null), NextLoad.oneRm(79.0, listOf(Lift(60.0, 5, 10.0))))
        assertEquals(NextLoad.OneRm(79, 83), NextLoad.oneRm(79.0, listOf(Lift(62.5, 8, 8.0), Lift(62.5, 6, 10.0))))
        assertEquals("under half a kilo isn't news", NextLoad.OneRm(79, null), NextLoad.oneRm(79.2, listOf(Lift(62.5, 8, 10.0))))
        assertEquals(NextLoad.OneRm(76, null), NextLoad.oneRm(null, listOf(Lift(60.0, 8, null))))
        assertNull(NextLoad.oneRm(null, emptyList()))
    }

    @Test fun formIsTheLatestRatedSessionInSixWeeks() {
        val day = 86_400_000L
        val now = 1_000 * day
        fun s(workout: Long, daysAgo: Int, kg: Double, reps: Int, rpe: Double?, kind: String = "") =
            SetWithTime(WorkoutSet(workoutId = workout, exerciseId = 1, exerciseOrder = 0, setIndex = 0, weightKg = kg, reps = reps, rpe = rpe, kind = kind, completed = true), now - daysAgo * day, "")
        val unratedSince = listOf(s(3, 2, 100.0, 5, null), s(2, 9, 60.0, 8, 8.0), s(2, 9, 62.5, 6, 10.0), s(1, 16, 90.0, 5, 8.0))
        assertEquals("60 × 8 with 2 left is a 10-rep max", 80.0, NextLoad.form(unratedSince, now)!!, 1e-9)
        assertNull("too old to say", NextLoad.form(listOf(s(1, 43, 90.0, 5, 8.0)), now))
        assertNull("warm-ups don't count", NextLoad.form(listOf(s(1, 1, 40.0, 5, 6.0, SetKind.WARMUP)), now))
        assertNull(NextLoad.form(emptyList(), now))
    }
}
