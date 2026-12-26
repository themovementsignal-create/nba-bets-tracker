package com.muir.bear.domain

import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.ExerciseType.BODYWEIGHT
import com.muir.bear.data.ExerciseType.LOAD_DISTANCE
import com.muir.bear.data.ExerciseType.TIMED
import com.muir.bear.data.ExerciseType.WEIGHT_REPS
import com.muir.bear.data.WorkoutSet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExerciseFixesTest {
    private fun sets(n: Int, reps: Int?, kg: Double? = null, target: String = "") =
        List(n) { WorkoutSet(workoutId = 1, exerciseId = 1, exerciseOrder = 0, setIndex = it, reps = reps, weightKg = kg, completed = true, target = target) }

    private fun type(name: String, done: List<WorkoutSet>, vararg plan: String, from: String = WEIGHT_REPS) = ExerciseFixes.betterType(name, from, done, plan.toList())

    @Test fun oneExerciseWrittenTwoWays() {
        val same = listOf(
            "DB Row" to "Dumbbell Rows", "Scapular Pull-Up" to "scapular Pull Ups", "Reverse Nordic" to "Reverse Nordics", "Leg Extension" to "Leg Extension (Machine)",
            "Hip Airplane" to "Hip Airplanes", "Farmer's Walk" to "Farmers Walk", "Bicep Curl" to "Biceps Curl", "KB Swing" to "Kettlebell Swings", "Cable Fly" to "Cable Flies",
        )
        for ((a, b) in same) assertEquals("$a / $b", ExerciseNames.key(a), ExerciseNames.key(b))
        val different = listOf(
            "Shoulder Press" to "Shoulder Press (Machine)", "Bench Press" to "Bench Press (Dumbbell)", "Leg Press" to "Leg Raise", "Split Squat" to "Squat", "Chin Up" to "Pull Up",
            "Bicep Curl" to "Bicep Curl (Barbell)",
        )
        for ((a, b) in different) assertNotEquals("$a / $b", ExerciseNames.key(a), ExerciseNames.key(b))
    }

    /** 800-odd exercises from a public list: no two different ones may look like the same one (the list has one of them twice). */
    @Test fun realNamesDontCollide() {
        val names = Regex("\\[\"((?:[^\"\\\\]|\\\\.)*)\",\\[").findAll(File("src/main/assets/exercise-muscles.json").readText()).map { it.groupValues[1] }.toList()
        assertTrue("read ${names.size}", names.size > 500)
        val clashes = names.groupBy(ExerciseNames::key).values.filter { it.size > 1 }
        assertEquals(listOf(listOf("Squat with Bands", "Squats - With Bands")), clashes)
    }

    @Test fun plansInMetresAndSecondsDecide() {
        assertEquals(LOAD_DISTANCE, type("Lizard Crawl", sets(3, 20), "20m"))
        assertEquals(LOAD_DISTANCE, type("Sandbag Drag", emptyList(), "30 m/side · 20 kg"))
        assertEquals(TIMED, type("Wall Lean", sets(3, 1), "30s/side"))
        assertNull("minutes aren't metres", type("Easy Row", sets(3, 20, 50.0), "20 min"))
        assertNull("a mixed plan says nothing", type("Sled Drag", sets(3, 8, 50.0), "20m", "8"))
        val typed = sets(1, 20, target = "20m").single()
        assertEquals(20.0, ExerciseFixes.repsWereMetres(typed)!!.distanceM!!, 1e-9)
        assertNull(ExerciseFixes.repsWereMetres(typed)!!.reps)
        assertNull("3 trips of 20 m aren't 3 m", ExerciseFixes.repsWereMetres(typed.copy(reps = 3)))
    }

    @Test fun carriesHoldsAndBodyweight() {
        assertEquals(LOAD_DISTANCE, type("Farmers Walk", sets(9, 1, 40.0)))
        assertEquals(TIMED, type("Deep Squat Hold", sets(3, 1)))
        assertEquals("a loaded stretch", TIMED, type("Couch Stretch", sets(9, 1, 5.0)))
        assertEquals(TIMED, type("Pull Up Hang", sets(9, 5), from = BODYWEIGHT))
        assertEquals(BODYWEIGHT, type("Shinbox Get Up", sets(5, 8)))
        assertEquals("two sets are enough when the plan has no weight either", BODYWEIGHT, type("Tib Raise", sets(2, 15), "15-20"))
    }

    @Test fun whatMustBeLeftAlone() {
        assertNull("weighted singles", type("Hang Clean", sets(9, 1, 80.0)))
        assertNull(type("Iso-Lateral Row (Machine)", sets(9, 1, 80.0)))
        assertNull("paused reps", type("Bench Press with 3 s Hold", sets(9, 5, 80.0)))
        assertNull("the plan asks for 10 kg", type("Box Cossack Squat", sets(9, 5), "5/side · 10 kg"))
        assertNull("too few to tell", type("Good Morning", sets(4, 10)))
        assertNull("new", type("Good Morning", emptyList(), "8-10"))
        assertNull("used a weight once", type("Dip", sets(9, 10) + sets(1, 8, 10.0)))
        for (n in listOf("Seated Jumps", "Lateral Bound", "Elephant Walks", "Barbell Spine")) assertNull(n, type(n, sets(9, 8)))
        assertNull(type("Plank", sets(9, 1), from = TIMED))
    }

    @Test fun joinsKeepTheOneYouUse() {
        fun e(id: Long, name: String, type: String = WEIGHT_REPS, custom: Boolean = true) = Exercise(id = id, name = name, type = type, isCustom = custom)
        val all = listOf(
            e(1, "DB Row"), e(2, "Dumbbell Row", custom = false), e(3, "Reverse Nordics"), e(4, "Reverse Nordic", BODYWEIGHT), e(5, "Pull Ups"), e(6, "Pull Up", BODYWEIGHT),
            e(7, "Bench Press"), e(8, "Leg Extensions"), e(9, "Leg Extension (Machine)"),
        )
        val done = mapOf(1L to sets(9, 8, 30.0), 3L to sets(9, 10), 5L to sets(9, 5, 10.0), 8L to sets(2, 10, 40.0), 9L to sets(9, 10, 40.0))
        val joins = ExerciseFixes.joins(all, done, inPlan = setOf(4L)).map { it.gone.id to it.keep.id }.toSet()
        // 5 and 6 are logged in different ways (is that 10 kg added?), so they're yours to decide.
        assertEquals(setOf(1L to 2L, 3L to 4L, 8L to 9L), joins)
        assertEquals("the one in your plan stays", 1L, ExerciseFixes.joins(all, done, inPlan = setOf(1L)).first { it.gone.id == 2L }.keep.id)
    }

    @Test fun importsFindTheExerciseYouHave() {
        val row = Exercise(id = 1, name = "Dumbbell Row", type = WEIGHT_REPS)
        val old = Exercise(id = 2, name = "DB Row", type = WEIGHT_REPS, archived = true)
        val library = ExerciseNames.Index(listOf(old, row))
        assertEquals("not the hidden one", 1L, library.find("DB row")!!.id)
        assertEquals(1L, library.find("Dumbbell Rows")!!.id)
        assertNull(library.find("Barbell Row"))
        assertEquals("a hidden one still beats a duplicate", 2L, ExerciseNames.Index(listOf(old)).find("db row")!!.id)
    }
}
