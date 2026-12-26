package com.muir.bear.domain

import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.WorkoutSet

/**
 * Works out which exercises are logged the wrong way, or kept under two names, from the name, the
 * plan and every set so far. Only clear cases: a wrong correction is worse than none.
 */
object ExerciseFixes {
    private val carries = setOf("carry", "farmer", "yoke", "crawl")
    private val holds = setOf("hold", "stretch", "pigeon", "plank", "isometric", "balance")
    /** Reps say little about these, so they stay as they are. */
    private val notReps = holds + setOf("hang", "jump", "hop", "pogo", "bound", "sprint", "throw", "walk", "walking", "run", "running", "breathing", "spine", "backbend")
    private val reps = setOf(ExerciseType.WEIGHT_REPS, ExerciseType.BODYWEIGHT)

    /** The metres in a target such as "20m" or "30 m/side", else null ("20 min" isn't one). */
    fun metres(target: String): Double? = Regex("^\\s*(\\d+(?:\\.\\d+)?)\\s*m(?:et(?:re|er)s?)?\\b", RegexOption.IGNORE_CASE).find(target)?.groupValues?.get(1)?.toDoubleOrNull()

    private fun isSeconds(target: String) = Regex("^\\s*\\d+(?:\\s*[-–]\\s*\\d+)?\\s*s(?:ecs?|econds?)?\\b", RegexOption.IGNORE_CASE).containsMatchIn(target)

    private fun unweighted(sets: List<WorkoutSet>) = sets.all { (it.weightKg ?: 0.0) == 0.0 }

    /** The type [name] should have, or null to leave it. [ticked] = every set done, [targets] = what plans ask for. */
    fun betterType(name: String, type: String, ticked: List<WorkoutSet>, targets: Collection<String>): String? {
        if (type !in reps) return null
        val words = ExerciseNames.words(name).toSet()
        val plan = targets.filter { it.isNotBlank() }
        val free = unweighted(ticked)
        val most = ticked.maxOfOrNull { it.reps ?: 0 } ?: 0
        val counted = ticked.count { (it.reps ?: 0) > 0 }
        return when {
            plan.isNotEmpty() && plan.all { metres(it) != null } -> ExerciseType.LOAD_DISTANCE
            plan.isNotEmpty() && plan.all { isSeconds(it) } -> ExerciseType.TIMED
            words.any { it in carries } -> ExerciseType.LOAD_DISTANCE
            // A hold gets logged as "1 rep". A weighted lift with "hold" in its name has more, and "Hang Clean" has weight.
            ticked.isNotEmpty() && words.any { it in holds } && most <= (if (free) 5 else 1) -> ExerciseType.TIMED
            ticked.isNotEmpty() && "hang" in words && free && most <= 5 -> ExerciseType.TIMED
            // Never a weight in five sets, or in two when the plan doesn't ask for one either.
            free && words.none { it in notReps } && plan.none { it.contains("kg", ignoreCase = true) } &&
                counted >= (if (plan.isEmpty()) 5 else 2) -> ExerciseType.BODYWEIGHT
            else -> null
        }.takeIf { it != type }
    }

    /** A set that had its metres typed in as reps, put right; null when it's fine. */
    fun repsWereMetres(s: WorkoutSet): WorkoutSet? {
        val m = metres(s.target) ?: return null
        return if (s.distanceM == null && s.reps != null && s.reps.toDouble() == m) s.copy(distanceM = m, reps = null) else null
    }

    data class Join(val keep: Exercise, val gone: Exercise)

    /**
     * Exercises that are the same one under two names. The one in your templates stays, then Bear's
     * own, then the one used most. Two that are logged in different ways are left for you to decide.
     */
    fun joins(all: List<Exercise>, sets: Map<Long, List<WorkoutSet>>, inPlan: Set<Long>): List<Join> =
        all.groupBy { ExerciseNames.key(it.name) }.values.filter { it.size > 1 }.flatMap { group ->
            val keep = group.minWith(compareBy({ it.archived }, { it.id !in inPlan }, { it.isCustom }, { -sets[it.id].orEmpty().size }, { it.id }))
            group.filter { it.id != keep.id && loggedAlike(keep, it, sets) }.map { Join(keep, it) }
        }

    private fun loggedAlike(a: Exercise, b: Exercise, sets: Map<Long, List<WorkoutSet>>): Boolean = a.type == b.type ||
        (a.type in reps && b.type in reps && listOf(a, b).filter { it.type == ExerciseType.WEIGHT_REPS }.all { unweighted(sets[it.id].orEmpty()) })
}
