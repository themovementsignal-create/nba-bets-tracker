package com.muir.bear.domain

import kotlin.math.roundToInt

/**
 * The few lifts a training block is judged on. You only see progress on a lift you repeat, so Bear
 * keeps these in view, says when one was missed, and asks at the review whether each one moved.
 */
object MainLifts {
    const val MOST = 8
    private const val FEWEST = 6

    /** A finished session: the template it came from (null: none) and the exercises with a working set ticked. */
    data class Session(val day: Long, val templateId: Long?, val name: String, val exercises: Set<Long>)

    /** [session]: its own session came round and was finished without it. Null: a whole round of sessions went by. */
    data class Missed(val session: String?, val day: Long)

    /** [lastDay]: last done, ever. [since]: sessions this block since then. */
    data class Turn(val lastDay: Long?, val since: Int, val missed: Missed?)

    /**
     * Days from one time to the next for lifts done [times] over [days]; null when too soon to say, or
     * when they come round about twice a week, from where strength grows best (ACSM position stand, 2026).
     */
    fun tooFarApart(times: List<Int>, days: Long): Int? {
        if (days < 14 || times.sum() == 0) return null
        val gap = days / times.average()
        return if (gap > 5) gap.roundToInt() else null
    }

    /** Sessions in which a lift should come up once: one of each template, or without templates a usual week's worth. */
    fun round(templates: Int, sessions: List<Session>, today: Long): Int {
        if (templates > 0) return templates
        val recent = sessions.map { it.day }.filter { it > today - 42 && it <= today }
        val first = recent.minOrNull() ?: return 2
        val weeks = ((today - first + 1) / 7.0).coerceAtLeast(1.0)
        return (recent.size / weeks).roundToInt().coerceAtLeast(2)
    }

    /**
     * Whether [lift] was missed. [sessions]: oldest first. [inTemplates]: the templates it's in now.
     * Only sessions since the block's [start] count, so a new block starts clean.
     */
    fun turn(lift: Long, sessions: List<Session>, inTemplates: Set<Long>, round: Int, start: Long): Turn {
        val last = sessions.indexOfLast { lift in it.exercises }
        val after = sessions.drop(last + 1).filter { it.day >= start }
        val skipped = after.lastOrNull { it.templateId != null && it.templateId in inTemplates }
        val missed = when {
            skipped != null -> Missed(skipped.name, skipped.day)
            after.size >= round -> Missed(null, after.first().day)
            else -> null
        }
        return Turn(sessions.getOrNull(last)?.day, after.size, missed)
    }

    /** [sessions]: how many it was in lately. [place]: how early it comes in its session (0 = first), null when it's in no template. */
    data class Candidate(val id: Long, val main: Set<String>, val also: Set<String>, val sessions: Int, val place: Int?)

    /**
     * Six to eight to start from: lifts working more than one muscle, the ones done most and placed
     * first in their session, without two that train the same muscles until every muscle has had its turn.
     */
    fun suggest(all: List<Candidate>): List<Long> {
        val planned = all.filter { it.place != null }
        val pool = (if (planned.size >= FEWEST) planned else all.filter { it.place != null || it.sessions >= 3 })
            .sortedWith(compareByDescending<Candidate> { it.sessions }.thenBy { it.place ?: Int.MAX_VALUE }.thenBy { it.id })
        val big = pool.filter { it.main.isNotEmpty() && it.main.size + it.also.size >= 2 }
        val picked = mutableListOf<Candidate>()
        for (c in big) {
            val covered = picked.flatMap { it.main }.toSet()
            if (picked.size < MOST && !covered.containsAll(c.main)) picked += c
        }
        for (c in big + pool) if (picked.size < FEWEST && c !in picked) picked += c
        return picked.sortedBy { pool.indexOf(it) }.map { it.id }
    }
}
