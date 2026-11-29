package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.WorkoutSet

// How a logged set is measured and written, by exercise type. Shared by the workout screen,
// history, PRs and the training report.

/** The number tracked for progress and PRs for one set, by exercise type. */
fun setScore(type: String, s: WorkoutSet): Double = when (type) {
    ExerciseType.TIMED -> (s.seconds ?: 0).toDouble()
    ExerciseType.LOAD_DISTANCE -> (s.weightKg ?: 0.0) * (s.distanceM ?: 0.0)
    ExerciseType.FLOORS -> (s.reps ?: 0).toDouble()
    ExerciseType.BODYWEIGHT -> {
        val w = s.weightKg ?: 0.0
        if (w > 0) Calc.epley(w, s.reps ?: 0) else (s.reps ?: 0).toDouble()
    }
    else -> Calc.epley(s.weightKg ?: 0.0, s.reps ?: 0)
}

fun scoreLabel(type: String) = when (type) {
    ExerciseType.TIMED -> "Longest hold (s)"
    ExerciseType.LOAD_DISTANCE -> "Best load × distance (kg·m)"
    ExerciseType.FLOORS -> "Most floors"
    ExerciseType.BODYWEIGHT -> "Best e1RM of added load (or reps)"
    else -> "Estimated 1RM (Epley, kg)"
}

/** "100 × 5", "+10 × 6", "45s", "80 kg × 20 m" etc. */
fun describeSet(type: String, s: WorkoutSet): String {
    val w = s.weightKg
    return when (type) {
        ExerciseType.TIMED -> buildString {
            append("${s.seconds ?: 0}s")
            if (w != null && w != 0.0) append(" @ ${Calc.fmt(w)} kg")
        }
        ExerciseType.LOAD_DISTANCE -> "${Calc.fmt(w ?: 0.0)} kg × ${Calc.fmt(s.distanceM ?: 0.0)} m"
        ExerciseType.FLOORS -> "${Calc.fmt((s.seconds ?: 0) / 60.0)} min · ${s.reps ?: 0} floors"
        ExerciseType.BODYWEIGHT -> {
            val load = when {
                w == null || w == 0.0 -> "BW"
                w > 0 -> "+${Calc.fmt(w)}"
                else -> Calc.fmt(w)
            }
            "$load × ${s.reps ?: 0}"
        }
        else -> "${Calc.fmt(w ?: 0.0)} × ${s.reps ?: 0}"
    }
}
