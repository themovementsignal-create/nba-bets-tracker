package com.muir.bear.domain

import com.muir.bear.data.Exercise
import java.util.Locale

/** Reads exercise names the way people write them, so "DB Rows" and "Dumbbell Row" are one exercise. */
object ExerciseNames {
    private val short = mapOf("db" to "dumbbell", "bb" to "barbell", "kb" to "kettlebell")

    /** Only ever done on a machine, so "(Machine)" says nothing. Elsewhere it does: a machine shoulder press is its own lift. */
    private val alwaysMachine = setOf("legextension", "legpress", "lyinglegcurl", "seatedlegcurl", "hipabduction", "hipadduction", "hipabductor", "hipadductor", "pecdeck")

    private fun singular(w: String) = when {
        w.length <= 2 || w.endsWith("ss") || w.endsWith("us") || w.endsWith("is") -> w
        w.endsWith("ies") -> w.dropLast(3) + "y"
        Regex("(ch|sh|ss|x)es$").containsMatchIn(w) -> w.dropLast(2)
        w.endsWith("s") -> w.dropLast(1)
        else -> w
    }

    /** The words of a name in lower case, short forms written out and plurals made single. */
    fun words(name: String): List<String> =
        name.lowercase(Locale.ROOT).replace(Regex("['’]"), "").split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }.map { short[it] ?: singular(it) }

    /** The same for two names that mean the same exercise, and different for any that might not. */
    fun key(name: String): String {
        val w = words(name)
        val bare = w.filter { it != "machine" }.joinToString("")
        return if (bare in alwaysMachine) bare else w.joinToString("")
    }

    /** Finds library exercises by name: exactly as written first, then the same name written another way. Hidden ones come last. */
    class Index(all: List<Exercise>) {
        private val exact = HashMap<String, Exercise>()
        private val close = HashMap<String, Exercise>()

        init { all.sortedBy { it.archived }.forEach(::add) }

        fun add(e: Exercise) {
            exact.putIfAbsent(e.name.trim().lowercase(Locale.ROOT), e)
            close.putIfAbsent(key(e.name), e)
        }

        fun find(name: String): Exercise? {
            val same = exact[name.trim().lowercase(Locale.ROOT)]
            val alike = close[key(name)]
            return if (same != null && (!same.archived || alike == null || alike.archived)) same else alike
        }
    }
}
