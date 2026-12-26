package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import com.muir.bear.domain.LiftTrend.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiftTrendTest {
    private val today = 1_000L

    /** One session of three equal sets, [ago] days back. */
    private fun session(ago: Int, kg: Double, reps: Int = 8, rpe: Double? = 8.0) = List(3) {
        SetWithTime(WorkoutSet(workoutId = 5_000L - ago, exerciseId = 1, exerciseOrder = 0, setIndex = it, weightKg = kg, reps = reps, rpe = rpe, completed = true), today - ago, "")
    }

    private fun view(vararg s: List<SetWithTime>, type: String = ExerciseType.WEIGHT_REPS) =
        LiftTrend.of(type, s.toList().flatten().sortedByDescending { it.startedAt }, today, 80.0) { it }

    @Test fun fourWeeksAgainstTheFourBefore() {
        val v = view(session(3, 63.0), session(10, 62.0), session(35, 60.0), session(70, 55.0), session(100, 90.0))
        assertEquals(Verdict.UP, v.verdict)
        assertEquals(84.0, v.recent!!, 1e-9)
        assertEquals(80.0, v.before!!, 1e-9)
        assertEquals("12 weeks, oldest first", listOf(930L, 965L, 990L, 997L), v.points.map { it.first })
    }

    @Test fun aSmallDipIsNoise() {
        assertEquals(Verdict.STEADY, view(session(3, 60.0), session(35, 60.0)).verdict)
        assertEquals(Verdict.STEADY, view(session(3, 58.0), session(35, 60.0)).verdict)
        assertEquals(Verdict.DOWN, view(session(3, 54.0), session(35, 60.0)).verdict)
    }

    @Test fun nothingToCompareWithSaysSo() {
        assertEquals(Verdict.NEW, view(session(3, 60.0)).verdict)
        assertEquals(Verdict.NEW, view().verdict)
        assertTrue(view().points.isEmpty())
    }

    @Test fun holdsGoByTheLongest() {
        fun hold(ago: Int, sec: Int) = listOf(SetWithTime(WorkoutSet(workoutId = 5_000L - ago, exerciseId = 1, exerciseOrder = 0, setIndex = 0, seconds = sec, completed = true), today - ago, ""))
        val v = view(hold(3, 45), hold(33, 40), type = ExerciseType.TIMED)
        assertEquals(Verdict.UP, v.verdict)
        assertEquals(45.0, v.recent!!, 1e-9)
    }

    @Test fun theLongViewKeepsUnratedYears() {
        val h = (session(3, 62.0) + session(10, 60.0) + session(400, 50.0, rpe = null) + session(500, 48.0, rpe = null))
        fun line(all: Boolean) = LiftTrend.line(ExerciseType.WEIGHT_REPS, h, Long.MIN_VALUE, 80.0, { it }, keepAll = all)
        assertEquals(2, line(false).points.size)
        assertEquals(4, line(true).points.size)
        assertTrue(line(true).repsOnly && !line(false).repsOnly)
    }

    @Test fun onlyClearHighsAreMarked() {
        assertEquals(setOf(1, 4), LiftTrend.highs(listOf(100.0, 104.0, 103.0, 104.5, 110.0, 109.0).mapIndexed { i, v -> i.toLong() to v }))
        assertTrue(LiftTrend.highs(emptyList()).isEmpty())
    }

    /** A list and the lift's own page must never disagree. */
    @Test fun aRowSaysWhatThePageSays() {
        fun row(vararg s: Pair<Int, Double>) = LiftTrend.summary(s.map { (ago, kg) -> today - ago to listOf(Strength.Lift(kg, 5, 8.0)) }, today)
        assertEquals("+10% on the 4 weeks before", row(3 to 66.0, 35 to 60.0)!!.note)
        assertEquals("Steady on the 4 weeks before", row(3 to 58.8, 35 to 60.0)!!.note)
        assertEquals("Flat for 4 weeks", row(3 to 59.0, 10 to 59.0, 17 to 59.0, 31 to 60.0, 38 to 60.0, 45 to 60.0)!!.note)
        // Three sessions each side and clearly down: that's a drop, not "flat".
        assertEquals("-10% on the 4 weeks before", row(3 to 54.0, 10 to 54.0, 17 to 54.0, 31 to 60.0, 38 to 60.0, 45 to 60.0)!!.note)
        assertEquals("New in the last 4 weeks", row(3 to 60.0)!!.note)
        assertEquals("Not done in the last 4 weeks", row(40 to 60.0)!!.note)
        assertTrue(row(3 to 66.0, 35 to 60.0)!!.up && !row(3 to 60.0, 35 to 60.0)!!.up)
        assertEquals(null, row(100 to 60.0))
    }
}
