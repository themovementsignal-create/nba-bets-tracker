package com.muir.bear.domain

import com.muir.bear.data.ExerciseType

/**
 * A first guess at a new exercise's type and rest from its name, so creating one mid-session is
 * one tap ("Assault Bike" → timed, "Sled Push" → load × distance). You can change both.
 */
object ExerciseGuess {
    private val timed = listOf("bike", "airdyne", "echo", "ski erg", "skierg", "rower", "row erg", "erg", "run", "sprint", "plank", "hang", "hold", "isometric", "wall sit", "jump rope", "skipping", "battle rope")
    private val distance = listOf("sled", "prowler", "carry", "farmer", "yoke", "walk")
    private val floors = listOf("stair", "step mill", "stepmill")
    private val bodyweight = listOf("chin", "pull-up", "pull up", "pullup", "dip", "push-up", "push up", "pushup", "muscle-up", "inverted row", "nordic", "pistol")

    fun type(name: String): String {
        val n = name.lowercase()
        // Rowing machine and "row erg" are timed; a dumbbell or barbell row is weight × reps.
        fun has(words: List<String>) = words.any { w -> Regex("(^|[^a-z])" + Regex.escape(w)).containsMatchIn(n) }
        return when {
            has(floors) -> ExerciseType.FLOORS
            has(distance) && !n.contains("lunge") -> ExerciseType.LOAD_DISTANCE
            has(bodyweight) && !n.contains("assisted machine") -> ExerciseType.BODYWEIGHT
            has(timed) && !Regex("(barbell|dumbbell|db|cable|seated|bent|pendlay|t-bar|chest.supported) row").containsMatchIn(n) -> ExerciseType.TIMED
            else -> ExerciseType.WEIGHT_REPS
        }
    }

    /** Rest to start with: short for intervals and holds, longer for lifts. */
    fun rest(type: String): Int = when (type) {
        ExerciseType.TIMED -> 60
        ExerciseType.FLOORS -> 0
        ExerciseType.LOAD_DISTANCE -> 120
        else -> 120
    }
}
