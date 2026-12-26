package com.muir.bear.domain

/** Holds done on one side and then the other. The order of a session is in [WorkoutFlow]. */
object Rounds {
    private val eachSide = Regex("(?:/|\\b(?:per|each|ea|a)\\s)\\s*(?:side|leg|arm|foot|hand)s?\\b|\\b(?:sides?|legs?|arms?)\\s+each\\b|\\beach\\s*$", RegexOption.IGNORE_CASE)

    /** True for a target done on one side and then the other: "20s/side", "30 s each leg". */
    fun perSide(target: String): Boolean = eachSide.containsMatchIn(target)
}
