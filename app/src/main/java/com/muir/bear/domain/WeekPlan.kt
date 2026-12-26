package com.muir.bear.domain

import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * What's left this week: for the two or three muscles being pushed, the hard sets done since Monday,
 * the ones your coming sessions already hold, and what to add to the next one to get there.
 */
object WeekPlan {
    /**
     * Hard sets a week to aim for: growth is better from about 10 (ACSM position stand, 2026), with less from each
     * extra set and no clear ceiling. A muscle that only helps counts half, the count that fits the studies best
     * (Pelland et al., 2025). 10 to 20 is the range Insights shades.
     */
    const val TARGET = 10
    const val MOST_MUSCLES = 3
    /** More than this at once is a different session, not a top-up. */
    private const val MOST_ADDED = 3
    private const val MOST_IN_ONE = 5

    data class Sets(val exerciseId: Long, val sets: Int)

    /** [main] counts a whole set, [also] half, as everywhere else ([Insights.setsPerMuscle]). [sessions]: how often lately. [offer]: may be suggested. */
    data class Lift(val id: Long, val name: String, val main: Set<String>, val also: Set<String>, val sessions: Int, val isMain: Boolean = false, val missed: Boolean = false, val offer: Boolean = true) {
        fun counts(muscle: String): Double = if (muscle in main) 1.0 else if (muscle in also) 0.5 else 0.0
    }

    /** [next]: hard sets in the coming session, [later]: in the ones after it this week. [add]: what to put in the next one. */
    data class Muscle(val muscle: String, val target: Int, val done: Double, val next: Double, val later: Double, val add: Sets?) {
        val reached: Boolean get() = short(done) == 0
        /** Whole sets still to find once everything planned is done. Under one set short is as good as there. */
        val left: Int get() = short(done + next + later)
        private fun short(have: Double) = (target - have).toInt().coerceAtLeast(0)
    }

    /**
     * How many more sessions this week can hold: your usual week less what's done, at least one while
     * there's a day for it. [weekday]: 1 = Monday to 7 = Sunday.
     */
    fun sessionsLeft(weekday: Int, trainedToday: Boolean, doneThisWeek: Int, perWeek: Double): Int {
        val days = 7 - weekday + if (trainedToday) 0 else 1
        return maxOf(1, perWeek.roundToInt() - doneThisWeek).coerceAtMost(days)
    }

    /** Sessions in a usual week, over up to 8 full weeks before [monday]. [days]: one per finished session. */
    fun perWeek(days: List<Long>, monday: Long): Double {
        val first = days.minOrNull() ?: return 0.0
        val weeks = ((monday - first + 6) / 7).coerceIn(0, 8)
        return if (weeks == 0L) 0.0 else days.count { it >= monday - weeks * 7 && it < monday } / weeks.toDouble()
    }

    /** [coming]: the working sets of each session left this week, the next one first; empty when the week is over. */
    fun of(push: List<String>, target: Int, done: Map<String, Double>, coming: List<List<Sets>>, lifts: Map<Long, Lift>): List<Muscle> {
        fun planned(muscle: String, sets: List<Sets>) = sets.sumOf { s -> (lifts[s.exerciseId]?.counts(muscle) ?: 0.0) * s.sets }
        // Suggestions build on each other: a row added for the upper back already helps the lats.
        val next = coming.firstOrNull().orEmpty().toMutableList()
        val adds = HashMap<String, Sets>()
        fun gap(m: String) = target - (done[m] ?: 0.0) - planned(m, next) - coming.drop(1).sumOf { planned(m, it) }
        if (coming.isNotEmpty()) for (m in push.sortedByDescending(::gap)) {
            val gap = gap(m)
            if (gap < 1) continue
            // Whole sets, spread over the sessions left.
            val want = ceil(gap.toInt() / coming.size.toDouble()).toInt().coerceIn(1, MOST_ADDED)
            val already = next.groupBy { it.exerciseId }.mapValues { (_, l) -> l.sumOf { it.sets } }
            fun room(l: Lift) = minOf(want, MOST_IN_ONE - (already[l.id] ?: 0))
            val pick = lifts.values.filter { it.offer && m in it.main && room(it) > 0 && (it.sessions > 0 || it.id in already) }.minWithOrNull(
                compareByDescending<Lift> { it.missed && it.id !in already }
                    .thenByDescending { room(it) == want }
                    .thenByDescending { it.id in already }
                    .thenByDescending { it.isMain }
                    .thenBy { it.main.size }
                    .thenByDescending { it.sessions }
                    .thenBy { it.name },
            ) ?: continue
            Sets(pick.id, room(pick)).let { adds[m] = it; next += it }
        }
        return push.map { m ->
            Muscle(m, target, done[m] ?: 0.0, planned(m, coming.firstOrNull().orEmpty()), coming.drop(1).sumOf { planned(m, it) }, adds[m])
        }
    }

    /** Your own pace: minutes a session takes per set. [sessions]: minutes and ticked sets. Null with fewer than three. */
    fun minutesPerSet(sessions: List<Pair<Int, Int>>): Double? =
        sessions.filter { it.first > 0 && it.second > 0 }.map { it.first.toDouble() / it.second }.takeIf { it.size >= 3 }?.let(Readiness::median)

    // ---------- Sets waiting for the next session ----------

    /** "12:2,15:3": exercise 12 twice, exercise 15 three times. */
    fun parse(raw: String?): List<Sets> = raw.orEmpty().split(',').mapNotNull { p ->
        val id = p.substringBefore(':').trim().toLongOrNull()
        val n = p.substringAfter(':', "").trim().toIntOrNull()
        if (id != null && n != null && n > 0) Sets(id, n) else null
    }.groupBy { it.exerciseId }.map { (id, l) -> Sets(id, l.sumOf { it.sets }) }

    fun format(sets: List<Sets>): String = sets.filter { it.sets > 0 }.joinToString(",") { "${it.exerciseId}:${it.sets}" }
}
