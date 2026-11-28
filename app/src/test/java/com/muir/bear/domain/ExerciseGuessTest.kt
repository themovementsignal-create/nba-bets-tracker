package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import org.junit.Assert.assertEquals
import org.junit.Test

class ExerciseGuessTest {
    @Test fun guessesTheTypeFromTheName() {
        assertEquals(ExerciseType.TIMED, ExerciseGuess.type("Assault Bike"))
        assertEquals(ExerciseType.TIMED, ExerciseGuess.type("Ski Erg sprints"))
        assertEquals(ExerciseType.TIMED, ExerciseGuess.type("Side Plank"))
        assertEquals(ExerciseType.TIMED, ExerciseGuess.type("Rower"))
        assertEquals(ExerciseType.WEIGHT_REPS, ExerciseGuess.type("Dumbbell Row"))
        assertEquals(ExerciseType.WEIGHT_REPS, ExerciseGuess.type("Chest-supported Row"))
        assertEquals(ExerciseType.LOAD_DISTANCE, ExerciseGuess.type("Sled Push"))
        assertEquals(ExerciseType.LOAD_DISTANCE, ExerciseGuess.type("Farmer Carry"))
        assertEquals(ExerciseType.WEIGHT_REPS, ExerciseGuess.type("Walking Lunge"))
        assertEquals(ExerciseType.FLOORS, ExerciseGuess.type("Stairmaster"))
        assertEquals(ExerciseType.BODYWEIGHT, ExerciseGuess.type("Weighted Chin-up"))
        assertEquals(ExerciseType.BODYWEIGHT, ExerciseGuess.type("Ring Dip"))
        assertEquals(ExerciseType.WEIGHT_REPS, ExerciseGuess.type("Landmine Press"))
        // "run" inside another word doesn't count.
        assertEquals(ExerciseType.WEIGHT_REPS, ExerciseGuess.type("Crunch"))
    }

    @Test fun restFollowsTheType() {
        assertEquals(60, ExerciseGuess.rest(ExerciseType.TIMED))
        assertEquals(120, ExerciseGuess.rest(ExerciseType.WEIGHT_REPS))
    }
}
