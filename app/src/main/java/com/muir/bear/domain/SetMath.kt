package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.isWarmup
import kotlin.math.roundToInt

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
 * share of the way to a first rep on your own. With an [rpe], the reps you had left count too.
 */
fun bodyweightReps(addedKg: Double, reps: Int, bodyKg: Double, rpe: Double? = null): Double {
    if (reps <= 0) return 0.0
    if (addedKg == 0.0) return Strength.possibleReps(reps, rpe)
    val ratio = Strength.e1rm(bodyKg + addedKg, reps, rpe) / bodyKg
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
        // No weight noted: just the reps, not "0 × 12".
        else -> if (w == null || w == 0.0) onlyReps(s) ?: "0 reps" else "${Calc.fmt(w)} × ${s.reps ?: 0}"
    }
}

// ---------- What a set still to do stands for ----------

private val number = Regex("\\d+(?:\\.\\d+)?")
private val kilos = Regex("(\\d+(?:\\.\\d+)?)\\s*kg")

/** The number a target starts with: "8-10" gives 8, "30s" gives 30. */
fun targetNumber(target: String): Double? = number.find(target)?.value?.toDoubleOrNull()

/**
 * This set with its empty boxes filled in, the way ticking it logs them: last session's numbers
 * ([before]), else those of the set [above], else the target's ("5 · 100 kg").
 */
fun WorkoutSet.filled(type: String, before: WorkoutSet?, above: WorkoutSet?): WorkoutSet {
    fun <N : Number> pick(own: N?, of: (WorkoutSet) -> N?): N? =
        own ?: before?.let(of)?.takeIf { it.toDouble() > 0 } ?: above?.let(of)?.takeIf { it.toDouble() > 0 }
    val aim = targetNumber(target)
    val kg = weightKg ?: before?.weightKg ?: above?.weightKg ?: kilos.find(target)?.groupValues?.get(1)?.toDoubleOrNull()
        ?: if (type == ExerciseType.BODYWEIGHT) 0.0 else null
    return when (type) {
        ExerciseType.TIMED -> copy(weightKg = kg, seconds = pick(seconds) { it.seconds } ?: aim?.toInt())
        ExerciseType.LOAD_DISTANCE -> copy(weightKg = kg, distanceM = pick(distanceM) { it.distanceM } ?: aim)
        ExerciseType.FLOORS -> copy(seconds = pick(seconds) { it.seconds }, reps = pick(reps) { it.reps } ?: aim?.toInt())
        else -> copy(weightKg = kg, reps = pick(reps) { it.reps } ?: aim?.toInt())
    }
}

/** A set still to do, in words: "62.5 × 7", "20s a side", or as much as is known ("8 reps"). "" when nothing is. */
fun describePlan(type: String, filled: WorkoutSet): String = when (type) {
    ExerciseType.TIMED -> if ((filled.seconds ?: 0) > 0) describeSet(type, filled) + (if (Rounds.perSide(filled.target)) " a side" else "") else ""
    ExerciseType.LOAD_DISTANCE -> if ((filled.distanceM ?: 0.0) > 0) describeSet(type, filled) else ""
    ExerciseType.FLOORS -> if ((filled.seconds ?: 0) > 0) describeSet(type, filled) else ""
    else -> if ((filled.reps ?: 0) == 0) "" else describeSet(type, filled)
}

/** The target as said out loud in a plan: "8-10 reps", "20m", and its load apart. */
fun targetWords(type: String, target: String): String {
    val t = target.substringBefore(" · ").trim()
    val countsReps = type == ExerciseType.WEIGHT_REPS || type == ExerciseType.BODYWEIGHT
    return if (countsReps && t.isNotEmpty() && t.all { it.isDigit() || it in "-–" }) (if (t == "1") "1 rep" else "$t reps") else t
}

// ---------- Compared with before ----------

/** The working sets of the last finished session. [history]: newest first. */
fun lastSession(history: List<SetWithTime>): List<WorkoutSet> {
    val last = history.firstOrNull()?.set?.workoutId
    return history.filter { it.set.workoutId == last && !it.set.isWarmup }.map { it.set }
}

/** Your best score before today; 0 when there's nothing to beat. */
fun bestBefore(type: String, history: List<SetWithTime>, bodyKg: Double): Double =
    history.filter { !it.set.isWarmup }.maxOfOrNull { setScore(type, it.set, bodyKg) }?.coerceAtLeast(0.0) ?: 0.0

/** The one set that is a record: the best of [sets], when it beats [best]. A first time is never one. */
fun recordIn(type: String, sets: List<WorkoutSet>, best: Double, bodyKg: Double): WorkoutSet? =
    sets.filter { it.completed && !it.isWarmup }.maxByOrNull { setScore(type, it, bodyKg) }
        ?.takeIf { best > 0 && setScore(type, it, bodyKg) > best + 1e-9 }

/** More than the same set last time. */
fun beats(type: String, set: WorkoutSet, before: WorkoutSet?, bodyKg: Double): Boolean =
    set.completed && !set.isWarmup && before != null && setScore(type, set, bodyKg) > setScore(type, before, bodyKg) + 1e-9

/** A score from [setScore] with its unit: "79 kg", "45 s", "12 reps". */
fun scoreText(type: String, score: Double): String = when (type) {
    ExerciseType.TIMED -> "${score.roundToInt()} s"
    ExerciseType.LOAD_DISTANCE -> "%,d kg·m".format(score.roundToInt())
    ExerciseType.FLOORS -> "${score.roundToInt()} floors"
    ExerciseType.BODYWEIGHT -> if (score < 1) "under 1 rep" else score.roundToInt().let { if (it == 1) "1 rep" else "$it reps" }
    else -> "${score.roundToInt()} kg"
}
