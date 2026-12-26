package com.muir.bear.domain

import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.isWarmup

/** How an exercise is going, for the small card behind its name. Same comparison as Insights: [Insights.strengthTrend]. */
object LiftTrend {
    enum class Verdict { UP, STEADY, DOWN, NEW }

    /** [points]: day to score over the last 12 weeks, oldest first. [recent] and [before]: the best of the last 4 weeks and of the 4 before. */
    data class View(val points: List<Pair<Long, Double>>, val recent: Double?, val before: Double?, val verdict: Verdict)

    const val WEEKS = 12

    /** An estimate can be out by about this much, so a smaller drop isn't one. */
    private const val NOISE_PCT = 5.0

    /** [dayOf] turns a start time into a day number. */
    fun of(type: String, history: List<SetWithTime>, today: Long, bodyKg: Double, dayOf: (Long) -> Long): View {
        val sessions = history.filter { !it.set.isWarmup }.groupBy { it.set.workoutId }.values
            .map { s -> dayOf(s.first().startedAt) to s.map { it.set } }.sortedBy { it.first }
        fun scores(sinceDay: Long): List<Pair<Long, Double>> {
            val within = sessions.filter { it.first > sinceDay }
            return if (type == ExerciseType.WEIGHT_REPS) Strength.perSession(within.map { (d, s) -> d to s.map { it.asLift() } })
            else within.map { (d, s) -> d to s.maxOf { setScore(type, it, bodyKg) } }.filter { it.second > 0 }
        }
        val t = Insights.strengthTrend(scores(today - 56), today)
        val change = t?.changePct
        val verdict = when {
            change == null -> Verdict.NEW
            change >= 1.0 -> Verdict.UP
            change < -NOISE_PCT -> Verdict.DOWN
            else -> Verdict.STEADY
        }
        return View(scores(today - WEEKS * 7), t?.recentBest, t?.priorBest, verdict)
    }
}
