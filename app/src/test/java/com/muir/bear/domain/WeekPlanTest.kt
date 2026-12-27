package com.muir.bear.domain

import com.muir.bear.domain.WeekPlan.Lift
import com.muir.bear.domain.WeekPlan.Sets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeekPlanTest {
    private val row = Lift(1, "Row", setOf("middle back", "lats"), setOf("biceps"), 8)
    private val pulldown = Lift(2, "Pulldown", setOf("lats"), setOf("biceps"), 5)
    private val curl = Lift(3, "Leg curl", setOf("hamstrings"), emptySet(), 6)
    private val deadlift = Lift(4, "Deadlift", setOf("hamstrings", "glutes", "lower back"), setOf("quadriceps"), 9, isMain = true)
    private val lifts = listOf(row, pulldown, curl, deadlift).associateBy { it.id }
    private fun plan(push: String, done: Map<String, Double>, vararg coming: List<Sets>, with: Map<Long, Lift> = lifts) =
        WeekPlan.of(push.split(","), 10, done, coming.toList(), with)

    @Test fun countsWhatIsDoneAndPlannedAndAsksForTheRest() {
        val m = plan("lats", mapOf("lats" to 4.0), listOf(Sets(1, 4))).single()
        assertEquals(4.0, m.next, 0.0)
        assertEquals(2, m.left)
        // Already in the session, but four sets of rows leave room for one more: a full top-up wins.
        assertEquals(Sets(2, 2), m.add)
        assertFalse(m.reached)
    }

    @Test fun nothingToAddOnceItIsCovered() {
        val m = plan("lats", mapOf("lats" to 6.0), listOf(Sets(1, 4))).single()
        assertEquals(0, m.left)
        assertNull(m.add)
        assertTrue(plan("lats", mapOf("lats" to 9.5), emptyList<Sets>()).single().reached)
    }

    @Test fun aTopUpStaysSmallAndIsSpreadOverTheSessionsLeft() {
        assertEquals(3, plan("hamstrings", emptyMap(), emptyList()).single().add?.sets)
        assertEquals(2, plan("hamstrings", mapOf("hamstrings" to 6.0), emptyList(), emptyList()).single().add?.sets)
        // No session left this week: no advice.
        assertNull(plan("hamstrings", emptyMap()).single().add)
    }

    @Test fun picksWhatIsInTheSessionThenAMissedMainLiftFirst() {
        assertEquals(3L, plan("hamstrings", mapOf("hamstrings" to 5.0), listOf(Sets(3, 2))).single().add?.exerciseId)
        assertEquals("a main lift before others", 4L, plan("hamstrings", emptyMap(), emptyList()).single().add?.exerciseId)
        val missed = lifts + (2L to pulldown.copy(isMain = true, missed = true))
        assertEquals(2L, plan("lats", mapOf("lats" to 6.0), listOf(Sets(1, 2)), with = missed).single().add?.exerciseId)
        assertNull("never something you don't do", plan("chest", emptyMap(), emptyList()).single().add)
        assertNull("nor one that's put away", plan("lats", emptyMap(), emptyList(), with = mapOf(2L to pulldown.copy(offer = false))).single().add)
    }

    @Test fun oneAdditionCanServeTwoMuscles() {
        val (back, lats) = plan("middle back,lats", mapOf("middle back" to 7.0, "lats" to 7.5), emptyList())
        assertEquals(Sets(1, 3), back.add)
        assertNull("the rows cover the lats too", lats.add)
        // But what's shown as planned is only what's really in there.
        assertEquals(0.0, lats.next, 0.0)
    }

    @Test fun sessionsLeftFollowYourUsualWeek() {
        assertEquals(2, WeekPlan.sessionsLeft(3, false, 1, 3.2))
        assertEquals("a day left always allows one", 1, WeekPlan.sessionsLeft(5, false, 3, 2.3))
        assertEquals("Sunday, trained already", 0, WeekPlan.sessionsLeft(7, true, 1, 3.0))
        assertEquals("no more than one a day", 2, WeekPlan.sessionsLeft(6, false, 0, 5.0))
        val monday = 20_000L
        assertEquals(2.0, WeekPlan.perWeek((1L..6L).flatMap { listOf(monday - 7 * it, monday - 7 * it + 3) } + monday, monday), 0.0)
        assertEquals(0.0, WeekPlan.perWeek(emptyList(), monday), 0.0)
    }

    @Test fun waitingSetsAddUpAndSurviveJunk() {
        assertEquals(listOf(Sets(12, 5), Sets(15, 3)), WeekPlan.parse("12:2,15:3,12:3,x:1,9:0,7"))
        assertEquals("12:5,15:3", WeekPlan.format(WeekPlan.parse("12:2,15:3,12:3")))
        assertTrue(WeekPlan.parse(null).isEmpty())
    }

    @Test fun paceIsYourOwn() {
        assertEquals(2.5, WeekPlan.minutesPerSet(listOf(40 to 16, 30 to 15, 60 to 20, 0 to 9))!!, 0.0)
        assertNull(WeekPlan.minutesPerSet(listOf(40 to 16)))
    }
}
