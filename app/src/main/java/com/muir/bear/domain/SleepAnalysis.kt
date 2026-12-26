package com.muir.bear.domain

import kotlin.math.roundToInt

/**
 * What a phone on the mattress can tell about a night: when you settled, when you moved and when
 * you were clearly awake. It can't see deep or REM sleep, so Bear doesn't guess at them.
 *
 * Movement is one number per minute (see SleepTracker). The rules below were set on 80 real nights:
 *  - Asleep, the sensor reads 0 or a faint noise under 1; a real movement is anywhere from 5 to 1000s.
 *  - A level that stays the same minute after minute isn't a person but the phone or the room (on
 *    those nights a steady hum started at about 04:45 every day and lasted until morning).
 *
 * The old score and stages ranked a night's minutes against each other, so every night came out
 * alike (90 to 97, and 0 minutes of REM). They're no longer shown.
 */
object SleepAnalysis {

    /** Movement in a minute that's more than sensor noise. */
    private const val REAL_MOVEMENT = 2f
    /** Minutes either side to compare with, and how alike (as a ratio) counts as the same level. */
    private const val AROUND = 7
    private const val SAME_LEVEL = 1.5f
    /** You're settled once there are this many minutes with at most one movement in them. */
    private const val SETTLED_MIN = 10

    data class Summary(
        /** Minutes with data. */
        val minutes: Int,
        /** Minutes until you first settled. */
        val settledAfter: Int,
        /** All awake minutes: settling, long restless spells and the end after your last settled stretch. */
        val awake: Int,
        /** Minutes with a movement while asleep. */
        val restless: Int,
        val snoreMin: Int,
    )

    /** For each minute: did you move? */
    fun moved(movement: List<Float>): List<Boolean> = List(movement.size) { i ->
        val x = movement[i]
        if (x < REAL_MOVEMENT) return@List false
        val around = (maxOf(0, i - AROUND)..minOf(movement.lastIndex, i + AROUND)).filter { it != i }.map { movement[it] }
        val same = around.count { it > 0 && maxOf(x, it) / minOf(x, it) <= SAME_LEVEL }
        !(around.size >= 4 && same * 2 >= around.size) // half or more at the same level: a steady hum
    }

    /** For each minute: awake? Lying awake without moving can't be told from sleep. */
    fun awake(movement: List<Float>): List<Boolean> {
        val moved = moved(movement)
        val n = moved.size
        fun settledFrom(i: Int) = i + SETTLED_MIN <= n && (i until i + SETTLED_MIN).count { moved[it] } <= 1
        val start = (0 until n).firstOrNull(::settledFrom) ?: return List(n) { true }
        val end = (n - SETTLED_MIN downTo 0).first(::settledFrom) + SETTLED_MIN
        return List(n) { i ->
            // In between: awake when most of the 7 minutes around it have movement.
            i < start || i >= end || (maxOf(0, i - 3)..minOf(n - 1, i + 3)).count { moved[it] } >= 4
        }
    }

    /**
     * Smart alarm: true when you've moved in the last 3 minutes, so waking you now is gentler than
     * from stillness. Needs at least 30 minutes of data.
     */
    fun isStirring(movement: List<Float>): Boolean =
        movement.size >= 30 && moved(movement.takeLast(3 + 2 * AROUND)).takeLast(3).any { it }

    fun summarise(movement: List<Float>, snoreSeconds: List<Int>): Summary {
        val awake = awake(movement)
        val moved = moved(movement)
        return Summary(
            minutes = movement.size,
            settledAfter = awake.indexOfFirst { !it }.let { if (it < 0) movement.size else it },
            awake = awake.count { it },
            restless = moved.indices.count { moved[it] && !awake[it] },
            snoreMin = (snoreSeconds.sum() / 60.0).roundToInt(),
        )
    }
}
