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
}
