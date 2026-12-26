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
        fun scores(sinceDay: Long) = line(type, history, sinceDay, bodyKg, dayOf).points
        val t = Insights.strengthTrend(scores(today - 56), today)
        return View(scores(today - WEEKS * 7), t?.recentBest, t?.priorBest, verdict(t))
    }

    private fun verdict(t: Insights.Trend?): Verdict {
        val change = t?.changePct ?: return Verdict.NEW
        return if (change >= 1.0) Verdict.UP else if (change < -NOISE_PCT) Verdict.DOWN else Verdict.STEADY
    }

    /** [points]: day to score. [repsOnly]: judged on the reps done alone, because some of these sessions weren't rated. */
    data class Line(val points: List<Pair<Long, Double>>, val repsOnly: Boolean)

    /**
     * Each session's best since [sinceDay]. A lift with ratings counts the reps you had left and leaves out
     * unrated sessions ([Strength.perSession]). [keepAll]: for the long view, where leaving out years of
     * unrated training would be worse, every session stays and all are judged on reps alone.
     */
    fun line(type: String, history: List<SetWithTime>, sinceDay: Long, bodyKg: Double, dayOf: (Long) -> Long, keepAll: Boolean = false): Line {
        val sessions = history.filter { !it.set.isWarmup }.groupBy { it.set.workoutId }.values
            .map { s -> dayOf(s.first().startedAt) to s.map { it.set } }.filter { it.first > sinceDay }.sortedBy { it.first }
        val byReps = sessions.map { (d, s) -> d to s.maxOf { setScore(type, it, bodyKg) } }.filter { it.second > 0 }
        if (type != ExerciseType.WEIGHT_REPS) return Line(byReps, false)
        val rated = Strength.perSession(sessions.map { (d, s) -> d to s.map { it.asLift() } })
        return if (keepAll && rated.size < byReps.size) Line(byReps, true) else Line(rated, false)
    }

    /** Where the line went clearly past everything before it (1% or more), to mark on the chart. */
    fun highs(points: List<Pair<Long, Double>>): Set<Int> {
        var best = points.firstOrNull()?.second ?: return emptySet()
        return points.indices.drop(1).filter { i -> (points[i].second >= best * 1.01).also { best = maxOf(best, points[i].second) } }.toSet()
    }

    /** A weight × reps lift in a list: its line over 12 weeks, and the last 4 weeks against the 4 before (null: not done in 4 weeks). */
    data class Summary(val points: List<Pair<Long, Double>>, val trend: Insights.Trend?) {
        val kg: Double get() = trend?.recentBest ?: points.last().second
        val up: Boolean get() = verdict(trend) == Verdict.UP
        val note: String get() = if (trend == null) "Not done in the last 4 weeks" else when (verdict(trend)) {
            Verdict.NEW -> "New in the last 4 weeks"
            Verdict.STEADY -> if (trend.plateau) "Flat for 4 weeks" else "Steady on the 4 weeks before"
            else -> "%+.0f%% on the 4 weeks before".format(trend.changePct)
        }
    }

    /** [sessions]: day to that session's working sets. Null when there's nothing in 12 weeks. */
    fun summary(sessions: List<Pair<Long, List<Strength.Lift>>>, today: Long): Summary? {
        fun since(days: Int) = Strength.perSession(sessions.filter { it.first > today - days }).sortedBy { it.first }
        return since(WEEKS * 7).takeIf { it.isNotEmpty() }?.let { Summary(it, Insights.strengthTrend(since(56), today)) }
    }
}
