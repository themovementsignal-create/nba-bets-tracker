package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetKind
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.isWarmup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetMathTest {
    private fun set(kg: Double? = null, reps: Int? = null, sec: Int? = null, m: Double? = null, kind: String = SetKind.NORMAL) =
        WorkoutSet(workoutId = 1, exerciseId = 1, exerciseOrder = 0, setIndex = 0, weightKg = kg, reps = reps, seconds = sec, distanceM = m, kind = kind)

    @Test fun scoresByType() {
        assertEquals(116.67, Calc.round2(setScore(ExerciseType.WEIGHT_REPS, set(100.0, 5), 80.0)), 1e-9)
        assertEquals(100.0, setScore(ExerciseType.WEIGHT_REPS, set(100.0, 1), 80.0), 1e-9)
        assertEquals("RPE is for trends, not PRs", 116.67, Calc.round2(setScore(ExerciseType.WEIGHT_REPS, set(100.0, 5).copy(rpe = 7.0), 80.0)), 1e-9)
        assertEquals(12.0, setScore(ExerciseType.BODYWEIGHT, set(0.0, 12), 80.0), 1e-9) // no load: reps
        assertEquals(45.0, setScore(ExerciseType.TIMED, set(sec = 45), 80.0), 1e-9)
        assertEquals(1600.0, setScore(ExerciseType.LOAD_DISTANCE, set(80.0, m = 20.0), 80.0), 1e-9)
        assertEquals(0.0, setScore(ExerciseType.WEIGHT_REPS, set(), 80.0), 1e-9) // empty set never counts
    }

    @Test fun bodyweightSetsShareOneScale() {
        fun s(kg: Double, reps: Int) = setScore(ExerciseType.BODYWEIGHT, set(kg, reps), 80.0)
        // Easiest to hardest: more help, less help, plain, loaded.
        val order = listOf(s(-40.0, 5), s(-35.0, 5), s(-35.0, 6), s(-10.0, 6), s(0.0, 5), s(10.0, 5), s(0.0, 12), s(20.0, 8))
        assertEquals(order.sorted(), order)
        assertEquals(order.size, order.distinct().size)
        // (80 + 10) × (1 + 5/30) = 105, which is 80 × (1 + 9.4/30).
        assertEquals(9.375, s(10.0, 5), 1e-9)
        // 40 kg of help × 5: 40 × 1.1667 = 47 of the 80 needed.
        assertEquals(0.583, s(-40.0, 5), 1e-3)
        assertEquals(1.0, s(0.0, 1), 1e-9)
        assertEquals(0.0, s(-20.0, 0), 1e-9)
    }

    @Test fun helpIsNotVolume() {
        assertEquals(0.0, setVolume(ExerciseType.BODYWEIGHT, set(-40.0, 5)), 1e-9)
        assertEquals(50.0, setVolume(ExerciseType.BODYWEIGHT, set(10.0, 5)), 1e-9)
        assertEquals(500.0, setVolume(ExerciseType.WEIGHT_REPS, set(100.0, 5)), 1e-9)
        assertEquals(0.0, setVolume(ExerciseType.LOAD_DISTANCE, set(80.0, m = 20.0)), 1e-9)
    }

    @Test fun describesByType() {
        assertEquals("102.5 × 5", describeSet(ExerciseType.WEIGHT_REPS, set(102.5, 5)))
        assertEquals("no weight noted", "12 reps", describeSet(ExerciseType.WEIGHT_REPS, set(null, 12)))
        assertEquals("+10 × 6", describeSet(ExerciseType.BODYWEIGHT, set(10.0, 6)))
        assertEquals("BW × 12", describeSet(ExerciseType.BODYWEIGHT, set(null, 12)))
        assertEquals("-20 × 8", describeSet(ExerciseType.BODYWEIGHT, set(-20.0, 8)))
        assertEquals("15s", describeSet(ExerciseType.TIMED, set(sec = 15)))
        assertEquals("80 kg × 20 m", describeSet(ExerciseType.LOAD_DISTANCE, set(80.0, m = 20.0)))
        assertEquals("20 m", describeSet(ExerciseType.LOAD_DISTANCE, set(m = 20.0)))
        // Imported with reps only: that's what was done, not "0 m" or "0s".
        assertEquals("120 kg × 1 rep", describeSet(ExerciseType.LOAD_DISTANCE, set(120.0, 1)))
        assertEquals("8 reps @ 40 kg", describeSet(ExerciseType.TIMED, set(40.0, 8)))
        assertEquals("10 min · 60 floors", describeSet(ExerciseType.FLOORS, set(reps = 60, sec = 600)))
    }

    @Test fun warmupFlag() {
        assertTrue(set(kind = SetKind.WARMUP).isWarmup)
        assertFalse(set(kind = SetKind.DROP).isWarmup)
    }

    @Test fun loadIsJudgedAgainstYourOwnBodyweight() {
        // +10 kg is a fifth of a 50 kg person and a tenth of a 100 kg one. By hand: (60 × 35/30) / 50 = 1.4 → 12 reps.
        assertEquals(12.0, bodyweightReps(10.0, 5, bodyKg = 50.0), 1e-9)
        assertEquals(8.5, bodyweightReps(10.0, 5, bodyKg = 100.0), 1e-9)
        assertEquals("plain reps don't depend on it", bodyweightReps(0.0, 9, 50.0), bodyweightReps(0.0, 9, 100.0), 1e-9)
        assertEquals("not weighed in yet", 80.0, bodyKg(emptyList()), 1e-9)
        assertEquals("one odd weigh-in changes nothing", 61.0, bodyKg(listOf(16.1, 61.0, 61.2, 60.8, 61.1)), 1e-9)
    }

    @Test fun unweightedLiftsAreBodyweightOnes() {
        fun sets(n: Int, kg: Double?) = List(n) { WorkoutSet(workoutId = 1, exerciseId = 1, exerciseOrder = 0, setIndex = it, weightKg = kg, reps = 10, completed = true) }
        val wr = ExerciseType.WEIGHT_REPS
        assertTrue(isReallyBodyweight("Hanging Knee Raise", wr, sets(5, null)))
        assertTrue(isReallyBodyweight("Cossack Squat", wr, sets(8, 0.0)))
        assertFalse("too few to tell", isReallyBodyweight("Hanging Knee Raise", wr, sets(4, null)))
        assertFalse("weighted once", isReallyBodyweight("Hanging Knee Raise", wr, sets(9, null) + sets(1, 5.0)))
        assertFalse("already another type", isReallyBodyweight("Plank", ExerciseType.TIMED, sets(9, null)))
        for (n in listOf("Seated Jumps", "Elevated Pigeon", "Deep Squat Hold", "Lateral Bound")) assertFalse(n, isReallyBodyweight(n, wr, sets(9, null)))
    }

    private val wr = ExerciseType.WEIGHT_REPS

    @Test fun emptyBoxesStandForLastTimeThenTheSetAboveThenTheTarget() {
        val open = set().copy(target = "8-10 · 40 kg")
        fun WorkoutSet.box() = weightKg to reps
        assertEquals(50.0 to 9, open.filled(wr, set(kg = 50.0, reps = 9), set(kg = 60.0, reps = 5)).box())
        assertEquals(60.0 to 5, open.filled(wr, null, set(kg = 60.0, reps = 5)).box())
        assertEquals(40.0 to 8, open.filled(wr, null, null).box())
        assertEquals("what you typed stays", 55.0 to 8, open.copy(weightKg = 55.0).filled(wr, null, null).box())
        assertEquals("nothing known", null to null, set().filled(wr, null, null).box())
        assertEquals("bodyweight starts at nothing added", 0.0 to 12, set().copy(target = "12").filled(ExerciseType.BODYWEIGHT, null, null).box())
        // An old import with only reps on a hold says nothing about the seconds.
        assertEquals(30, set().copy(target = "30s").filled(ExerciseType.TIMED, set(reps = 15, sec = 0), null).seconds)
        assertEquals(20.0, set().copy(target = "20m/side").filled(ExerciseType.LOAD_DISTANCE, null, null).distanceM!!, 1e-9)
    }

    @Test fun plansSayOnlyWhatIsKnown() {
        assertEquals("62.5 × 7", describePlan(wr, set(kg = 62.5, reps = 7)))
        assertEquals("8 reps", describePlan(wr, set(reps = 8)))
        assertEquals("", describePlan(wr, set()))
        assertEquals("20s a side", describePlan(ExerciseType.TIMED, set(sec = 20).copy(target = "20s/side")))
        assertEquals("", describePlan(ExerciseType.TIMED, set()))
        assertEquals("28 kg × 30 m", describePlan(ExerciseType.LOAD_DISTANCE, set(kg = 28.0, m = 30.0)))
        assertEquals("8-10 reps", targetWords(wr, "8-10 · 40 kg"))
        assertEquals("8-10/side", targetWords(wr, "8-10/side"))
        assertEquals("30s", targetWords(ExerciseType.TIMED, "30s"))
        assertEquals("", targetWords(wr, ""))
    }

    @Test fun onlyTheBestSetIsTheRecord() {
        fun done(id: Long, kg: Double, reps: Int, kind: String = "") = set(kg = kg, reps = reps, kind = kind).copy(id = id, completed = true)
        val sets = listOf(done(1, 140.0, 5, SetKind.WARMUP), done(2, 105.0, 5), done(3, 110.0, 5), done(4, 110.0, 5), done(5, 130.0, 5).copy(completed = false))
        assertEquals("the first to reach it", 3L, recordIn(wr, sets, 116.7, 80.0)!!.id)
        assertEquals(null, recordIn(wr, sets, 200.0, 80.0))
        assertEquals("a first time isn't a record", null, recordIn(wr, sets, 0.0, 80.0))
        assertTrue(beats(wr, sets[1], set(kg = 100.0, reps = 5), 80.0))
        assertFalse("the same again", beats(wr, sets[1], set(kg = 105.0, reps = 5), 80.0))
        assertFalse("not done yet", beats(wr, sets[4], set(kg = 100.0, reps = 5), 80.0))
        assertFalse(beats(wr, sets[1], null, 80.0))
    }

    @Test fun scoresHaveUnits() {
        assertEquals("79 kg", scoreText(wr, 79.2))
        assertEquals("45 s", scoreText(ExerciseType.TIMED, 45.0))
        assertEquals("12 reps", scoreText(ExerciseType.BODYWEIGHT, 12.3))
        assertEquals("under 1 rep", scoreText(ExerciseType.BODYWEIGHT, 0.8))
    }
}
