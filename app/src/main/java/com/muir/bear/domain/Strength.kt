package com.muir.bear.domain

import kotlin.math.roundToInt

/**
 * Estimated one-rep max: the one formula used everywhere in Bear.
 *
 * Epley: weight × (1 + reps / 30), where reps are the reps you *could* have done: the ones you did
 * plus the ones left in the tank (10 − RPE). 60 kg × 8 at RPE 8 counts as a 10-rep max.
 *
 * Why this one: on 320 rated sets of real training it predicted the next session's load better
 * (4.9% typical error) than the RTS percentage chart (6.6%) or Brzycki (6.5%). It also agrees with
 * itself: a set with nothing left reads the same with or without its rating, which the chart didn't,
 * so starting to rate sets no longer looks like a jump in strength.
 *
 * Any such estimate is good to about ±5%, and less the higher the reps: studies find formulas hold
 * up to about 10 reps to failure. Reps past [MAX_REPS] therefore add nothing.
 */
object Strength {
    const val MAX_REPS = 15.0

    /** Reps you could have done. An unrated set (or a rating under 6, too vague to use) counts as all you had. */
    fun possibleReps(reps: Int, rpe: Double?): Double = reps + (if (rpe != null && rpe in 6.0..10.0) 10.0 - rpe else 0.0)

    private fun factor(possibleReps: Double): Double =
        if (possibleReps <= 1.0) 1.0 else 1 + minOf(possibleReps, MAX_REPS) / 30.0

    /** What the set says you could lift once. With no [rpe]: judged on the reps done alone. */
    fun e1rm(weightKg: Double, reps: Int, rpe: Double? = null): Double =
        if (weightKg <= 0 || reps <= 0) 0.0 else weightKg * factor(possibleReps(reps, rpe))

    /** Load for [reps] at [targetRpe] given an estimated 1RM, rounded to [step] kg. */
    fun suggestedLoad(e1rm: Double, reps: Int, targetRpe: Double, step: Double = 2.5): Double? {
        if (e1rm <= 0 || reps < 1 || possibleReps(reps, targetRpe) > MAX_REPS) return null
        return (e1rm / factor(possibleReps(reps, targetRpe)) / step).roundToInt() * step
    }

    data class Lift(val weightKg: Double, val reps: Int, val rpe: Double?)

    /**
     * Best estimate per session, for charts and trends: [sessions] maps anything (a day, an id) to
     * that session's working sets. Like is compared with like: once two sessions have ratings, only
     * rated sessions count, because an unrated set hides how much was left. With fewer, every
     * session is judged on reps alone.
     */
    fun <K> perSession(sessions: List<Pair<K, List<Lift>>>): List<Pair<K, Double>> {
        val rated = sessions.filter { (_, sets) -> sets.any { it.rpe != null } }
        val useRatings = rated.size >= 2
        return (if (useRatings) rated else sessions).mapNotNull { (key, sets) ->
            sets.maxOfOrNull { e1rm(it.weightKg, it.reps, if (useRatings) it.rpe else null) }?.takeIf { it > 0 }?.let { key to it }
        }
    }
}
