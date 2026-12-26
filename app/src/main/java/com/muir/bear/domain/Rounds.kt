package com.muir.bear.domain

/** The order things are done in: exercises done together go round, and each-side holds do both sides. */
object Rounds {
    /**
     * Who's next after exercise [at] in a superset, going round. [open] says, for each exercise in
     * order, whether it still has a set to do. Null when they're all finished.
     */
    fun next(open: List<Boolean>, at: Int): Int? = (1..open.size).map { (at + it) % open.size }.firstOrNull { open[it] }

    /** The rest comes after the round: when nobody further down the round still has a set to do. */
    fun restsAfter(open: List<Boolean>, at: Int): Boolean = open.drop(at + 1).none { it }

    private val eachSide = Regex("(?:/|\\b(?:per|each|ea|a)\\s)\\s*(?:side|leg|arm|foot|hand)s?\\b|\\b(?:sides?|legs?|arms?)\\s+each\\b|\\beach\\s*$", RegexOption.IGNORE_CASE)

    /** True for a target done on one side and then the other: "20s/side", "30 s each leg". */
    fun perSide(target: String): Boolean = eachSide.containsMatchIn(target)
}
