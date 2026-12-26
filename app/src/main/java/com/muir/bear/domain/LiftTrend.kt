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

    /** [pct]: along the line through every session, start to end. [verdict]: NEW with under four sessions, UP or DOWN only when it's clear. */
    data class Move(val pct: Double, val verdict: Verdict)

    /**
     * Did a lift move over a block? One session can be several percent off, so first against last calls
     * a flat lift "up" 37 times in 100. This takes the middle slope between every two sessions, and calls
     * it a move only past one and a half times the lift's own usual jump from session to session (and 1%):
     * 14 in 100 at six sessions, 8 at twelve, while a real 8% gain is seen 64 and 80 times in 100.
     */
    fun move(points: List<Pair<Long, Double>>): Move? {
        val p = points.groupBy { it.first }.map { (d, l) -> d to l.maxOf { it.second } }.sortedBy { it.first }
        if (p.size < 2) return null
        fun mid(xs: List<Double>) = Readiness.median(xs)!!
        val slope = mid(p.indices.flatMap { i -> (i + 1..p.lastIndex).map { j -> (p[j].second - p[i].second) / (p[j].first - p[i].first) } })
        val middle = mid(p.map { it.second })
        // Where the line starts: the middle level, less half the climb.
        val climb = slope * (p.last().first - p.first().first)
        val from = (middle - climb / 2).takeIf { it > 0 } ?: return null
        val pct = climb / from * 100
        val jump = mid(p.zipWithNext { a, b -> kotlin.math.abs(b.second - a.second) / a.second * 100 })
        val clear = maxOf(1.0, 1.5 * jump)
        return Move(pct, if (p.size < 4) Verdict.NEW else if (pct >= clear) Verdict.UP else if (pct <= -clear) Verdict.DOWN else Verdict.STEADY)
    }

    /** A lift over a block: its line, and whether it moved. */
    data class Block(val points: List<Pair<Long, Double>>, val move: Move?)

    /**
     * The block's page and the report both ask here. A bodyweight lift is drawn by the reps you did, but it
     * only counts as moved when the reps you had left say so too: 4 near your limit and then an easy 2 is
     * the same strength. On made-up people whose sets got harder or easier part-way, reps alone called 72
     * flat lifts in 100 a move at six sessions, reps with those left 36, and both together 26 (7 when
     * effort stayed the same). What it misses reads as no clear change.
     */
    fun block(type: String, history: List<SetWithTime>, sinceDay: Long, bodyKg: Double, dayOf: (Long) -> Long): Block {
        val points = line(type, history, sinceDay, bodyKg, dayOf).points
        val move = move(points)
        if (type != ExerciseType.BODYWEIGHT || move == null) return Block(points, move)
        val withLeft = history.filter { !it.set.isWarmup && it.set.rpe != null && dayOf(it.startedAt) > sinceDay }.groupBy { it.set.workoutId }.values
            .map { s -> dayOf(s.first().startedAt) to s.maxOf { bodyweightReps(it.set.weightKg ?: 0.0, it.set.reps ?: 0, bodyKg, it.set.rpe) } }.filter { it.second > 0 }
        val second = move(withLeft)?.takeIf { it.verdict != Verdict.NEW }
        return Block(points, if (second == null) move else agreed(move, second))
    }

    /** The smaller of the two moves, and only a move at all when both call it. */
    private fun agreed(a: Move, b: Move) = Move(
        if (a.pct * b.pct <= 0) 0.0 else if (kotlin.math.abs(a.pct) < kotlin.math.abs(b.pct)) a.pct else b.pct,
        if (a.verdict == b.verdict || a.verdict == Verdict.NEW) a.verdict else Verdict.STEADY,
    )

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
