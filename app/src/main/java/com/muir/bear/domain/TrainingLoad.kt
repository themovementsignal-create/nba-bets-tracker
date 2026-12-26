package com.muir.bear.domain

/**
 * Training load of a session: session RPE × minutes (Foster's session-RPE method), the input to
 * weekly load and to fitness and fatigue. One place for the two things that quietly spoil it.
 */
object TrainingLoad {
    /** Longer than this between the last ticked set and Finish: Finish was forgotten, not trained. */
    const val FORGOTTEN_MIN = 20

    /** Rated sessions needed before an unrated one is filled in. */
    private const val ENOUGH_RATED = 3

    /** Minutes trained. A workout left running ends at its last ticked set ([lastSetAt], null when unknown). */
    fun minutes(startedAt: Long, endedAt: Long, lastSetAt: Long?): Int {
        val end = if (lastSetAt != null && lastSetAt > startedAt && endedAt - lastSetAt > FORGOTTEN_MIN * 60_000L) lastSetAt else endedAt
        return ((end - startedAt) / 60_000).toInt().coerceAtLeast(0)
    }

    data class Session(val day: Long, val minutes: Int, val rpe: Int?)

    /**
     * Load per session (day to load). A session you didn't rate still tired you, so it gets your
     * usual rating (the median of the last ten before it) rather than nothing. Sessions from before
     * you'd rated three are left out: there's nothing to judge them by.
     */
    fun daily(sessions: List<Session>): List<Pair<Long, Double>> {
        val rated = ArrayList<Double>()
        return sessions.sortedBy { it.day }.mapNotNull { s ->
            val rpe = s.rpe?.toDouble()?.also { rated += it }
                ?: Readiness.median(rated.takeLast(10)).takeIf { rated.size >= ENOUGH_RATED }
                ?: return@mapNotNull null
            s.day to rpe * s.minutes
        }
    }
}
