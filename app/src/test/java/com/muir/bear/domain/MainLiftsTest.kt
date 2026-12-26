package com.muir.bear.domain

import com.muir.bear.domain.MainLifts.Candidate
import com.muir.bear.domain.MainLifts.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MainLiftsTest {
    private val squat = 1L
    private val bench = 2L
    private val lower = 10L
    private val upper = 11L
    private fun s(day: Long, template: Long?, vararg done: Long) = Session(day, template, "T$template", done.toSet())

    @Test fun missedWhenItsOwnSessionWasFinishedWithoutIt() {
        val sessions = listOf(s(100, lower, squat), s(103, upper, bench), s(106, lower, 9L))
        val t = MainLifts.turn(squat, sessions, setOf(lower), 2, start = 90)
        assertEquals("T10", t.missed?.session)
        assertEquals(106L, t.missed?.day)
        assertEquals(100L, t.lastDay)
        assertEquals(2, t.since)
        // The upper lift wasn't due.
        assertNull(MainLifts.turn(bench, sessions, setOf(upper), 2, start = 90).missed)
        // Done since: nothing to say.
        assertNull(MainLifts.turn(squat, sessions + s(109, upper, squat), setOf(lower), 2, start = 90).missed)
    }

    @Test fun missedWhenAWholeRoundGoesByWithoutItsSession() {
        val sessions = listOf(s(100, lower, squat), s(103, upper, bench), s(105, upper, bench))
        val t = MainLifts.turn(squat, sessions, setOf(lower), 2, start = 90)
        assertNull(t.missed!!.session)
        assertEquals(2, t.since)
    }

    @Test fun aNewBlockStartsClean() {
        val old = listOf(s(80, lower), s(83, upper), s(86, lower))
        assertNull(MainLifts.turn(squat, old, setOf(lower), 2, start = 90).missed)
        // One session into the new block, and not its own: not missed yet.
        assertNull(MainLifts.turn(squat, old + s(91, upper, bench), setOf(lower), 2, start = 90).missed)
    }

    @Test fun aRoundIsOneOfEachTemplateOrAUsualWeek() {
        assertEquals(3, MainLifts.round(3, emptyList(), 100))
        assertEquals(4, MainLifts.round(0, (0L..41L).filter { it % 7 in listOf(0L, 2L, 4L, 5L) }.map { s(100 - it, null) }, 100))
        assertEquals(2, MainLifts.round(0, emptyList(), 100))
    }

    @Test fun saysHowFarApartTheyComeUntilItsAboutTwiceAWeek() {
        // Three sessions in nine days, each lift in one of them; then the same lifts in two of the three.
        assertEquals(9, MainLifts.tooFarApart(listOf(4, 4, 4), 36))
        assertEquals(null, MainLifts.tooFarApart(listOf(8, 8, 8), 36))
        assertEquals(7, MainLifts.tooFarApart(listOf(6, 6), 42))
        assertEquals("too soon to say", null, MainLifts.tooFarApart(listOf(1, 1), 10))
        assertEquals("nothing done yet", null, MainLifts.tooFarApart(listOf(0, 0), 30))
        assertEquals(null, MainLifts.tooFarApart(emptyList(), 30))
    }

    @Test fun suggestsBigLiftsFromTheProgramThatCoverDifferentMuscles() {
        fun c(id: Long, main: String, also: String, sessions: Int, place: Int?) = Candidate(id, Calc.tags(main), Calc.tags(also), sessions, place)
        val all = listOf(
            c(1, "quadriceps,glutes", "hamstrings", 9, 0), c(2, "chest,triceps", "shoulders", 8, 0), c(3, "lats,biceps", "forearms", 8, 1),
            c(4, "quadriceps,glutes", "calves", 7, 1), c(5, "calves", "", 9, 4), c(6, "hamstrings,glutes", "lower back", 5, 2),
            c(7, "shoulders,triceps", "traps", 4, 2), c(8, "middle back,lats", "biceps", 3, 3), c(9, "chest", "shoulders", 12, null),
        )
        val got = MainLifts.suggest(all)
        assertEquals(listOf(1L, 2L, 3L), got.take(3))
        assertTrue("one squat pattern before a second", 4L !in got)
        assertTrue("small lifts and ones outside the program stay out", 5L !in got && 9L !in got)
        assertTrue(got.size in 6..8)
        assertTrue(MainLifts.suggest(emptyList()).isEmpty())
        // A new program nobody has trained yet: the lifts placed first.
        assertEquals(6, MainLifts.suggest(all.map { it.copy(sessions = 0) }).size)
    }
}
