package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.WorkoutSet

// How a logged set is measured and written, by exercise type. Shared by the workout screen,
// history, PRs and the training report.

/** Used until you've logged a bodyweight. */
const val DEFAULT_BODY_KG = 80.0

/**
 * The bodyweight that added load and help are scored against: the middle of your last 14 weigh-ins
 * ([newestFirst]). One number for every set, old and new, so a change in weight never makes a PR.
 */
fun bodyKg(newestFirst: List<Double>): Double = Readiness.median(newestFirst.filter { it > 0 }.take(14)) ?: DEFAULT_BODY_KG

/**
 * A bodyweight set as reps at bodyweight, so loaded, plain and assisted sets sit on one scale:
 * 12 plain reps score 12; +10 kg × 5 scores about 9 at 80 kg, 12 at 50 kg; with help you score between 0 and 1, the
 * share of the way to a first rep on your own.
 */
fun bodyweightReps(addedKg: Double, reps: Int, bodyKg: Double): Double {
    if (reps <= 0) return 0.0
    if (addedKg == 0.0) return reps.toDouble()
    val ratio = Strength.e1rm(bodyKg + addedKg, reps) / bodyKg
    val twoReps = 1 + 2 / 30.0
    return when {
        ratio <= 1 -> ratio
        ratio <= twoReps -> 1 + (ratio - 1) / (twoReps - 1)
        else -> (ratio - 1) * 30
    }
}

/**
 * The number tracked for PRs for one set, by exercise type: what you did, not what you might have
 * done, so RPE plays no part here (see [Strength.perSession] for trends, where it does).
 */
fun setScore(type: String, s: WorkoutSet, bodyKg: Double): Double = when (type) {
    ExerciseType.TIMED -> (s.seconds ?: 0).toDouble()
    ExerciseType.LOAD_DISTANCE -> (s.weightKg ?: 0.0) * (s.distanceM ?: 0.0)
    ExerciseType.FLOORS -> (s.reps ?: 0).toDouble()
    ExerciseType.BODYWEIGHT -> bodyweightReps(s.weightKg ?: 0.0, s.reps ?: 0, bodyKg)
    else -> Strength.e1rm(s.weightKg ?: 0.0, s.reps ?: 0)
}

/** A working set as [Strength] sees it. */
fun WorkoutSet.asLift() = Strength.Lift(weightKg ?: 0.0, reps ?: 0, rpe)

/** Weight lifted in a set: load × reps. Help from a band or machine isn't weight lifted, so it counts 0, never less. */
fun setVolume(type: String, s: WorkoutSet): Double = when (type) {
    ExerciseType.WEIGHT_REPS, ExerciseType.BODYWEIGHT -> ((s.weightKg ?: 0.0).coerceAtLeast(0.0)) * (s.reps ?: 0)
    else -> 0.0
}

/**
 * A lift logged as weight × reps that has never had a weight in five sets or more (Hanging Knee
 * Raise from Strong): it's a bodyweight one. Jumps, stretches and holds are left alone.
 */
fun isReallyBodyweight(name: String, type: String, ticked: List<WorkoutSet>): Boolean =
    type == ExerciseType.WEIGHT_REPS && !Muscles.isNotStrength(name) && !name.contains("hold", ignoreCase = true) &&
        ticked.count { (it.reps ?: 0) > 0 } >= 5 && ticked.all { (it.weightKg ?: 0.0) == 0.0 }

fun scoreLabel(type: String) = when (type) {
    ExerciseType.TIMED -> "Longest hold (s)"
    ExerciseType.LOAD_DISTANCE -> "Best load × distance (kg·m)"
    ExerciseType.FLOORS -> "Most floors"
    ExerciseType.BODYWEIGHT -> "Reps at bodyweight (load and help converted)"
    else -> "Estimated 1RM (kg)"
}

private fun onlyReps(s: WorkoutSet): String? = s.reps?.takeIf { it > 0 }?.let { if (it == 1) "1 rep" else "$it reps" }

/** "100 × 5", "+10 × 6", "45s", "80 kg × 20 m" etc. */
fun describeSet(type: String, s: WorkoutSet): String {
    val w = s.weightKg
    return when (type) {
        // Imported sets often have only reps: say those, never "0s" or "0 m".
        ExerciseType.TIMED -> buildString {
            append(if ((s.seconds ?: 0) > 0) "${s.seconds}s" else onlyReps(s) ?: "0s")
            if (w != null && w != 0.0) append(" @ ${Calc.fmt(w)} kg")
        }
        ExerciseType.LOAD_DISTANCE -> buildString {
            if (w != null && w != 0.0) append("${Calc.fmt(w)} kg × ")
            append(if ((s.distanceM ?: 0.0) > 0) "${Calc.fmt(s.distanceM)} m" else onlyReps(s) ?: "0 m")
        }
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
