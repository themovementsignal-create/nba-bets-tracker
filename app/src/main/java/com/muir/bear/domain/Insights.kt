package com.muir.bear.domain

import java.time.Instant
import java.time.ZoneId
import kotlin.math.sqrt

/**
 * Training and recovery analytics from data Bear already has. All days are epoch days.
 * Methods are deliberately simple and published:
 *  - Hard sets per muscle: working sets taken reasonably close to failure (RPE 7+, or unrated);
 *    main muscles count 1, "also works" counts ½ (common convention in volume research).
 *  - Fitness/fatigue: Banister impulse-response, as exponentially weighted averages of daily
 *    load (session RPE × minutes) with 42-day (fitness) and 7-day (fatigue) time constants,
 *    the same constants TrainingPeaks uses. Form = fitness − fatigue, read at the start of the day.
 *  - Sleep: hours short of your stated need over 7 nights, long nights paying back short ones; regularity as the spread (standard
 *    deviation) of bed and wake times.
 *  - Plateau: best estimated 1RM in the last 4 weeks vs the 4 weeks before.
 */
object Insights {

    // ---------- Hard sets per muscle ----------

    data class SetForVolume(val day: Long, val muscles: List<String>, val secondary: List<String>, val rpe: Double?, val warmUp: Boolean)

    fun isHard(s: SetForVolume): Boolean = !s.warmUp && (s.rpe == null || s.rpe >= 7.0)

    /** Hard sets per muscle for days in [from, to]. */
    fun setsPerMuscle(sets: List<SetForVolume>, from: Long, to: Long): Map<String, Double> {
        val out = mutableMapOf<String, Double>()
        for (s in sets) {
            if (s.day < from || s.day > to || !isHard(s)) continue
            s.muscles.forEach { out[it] = (out[it] ?: 0.0) + 1.0 }
            s.secondary.filter { it !in s.muscles }.forEach { out[it] = (out[it] ?: 0.0) + 0.5 }
        }
        return out
    }

    // ---------- Fitness / fatigue ----------

    data class LoadDay(val day: Long, val load: Double, val fitness: Double, val fatigue: Double) {
        val form: Double get() = fitness - fatigue
    }

    /**
     * Fitness and fatigue at the end of each day from [loads] (day to session RPE × minutes; several
     * sessions on a day add up), from the first day with load up to [today].
     *
     * Both averages start from nothing, and the slow one takes months to fill, so uncorrected the
     * first weeks always read as heavy fatigue. Dividing by the share of history seen so far takes
     * that out: steady training reads as balanced from the start.
     */
    fun fitnessFatigue(loads: List<Pair<Long, Double>>, today: Long, fitnessDays: Double = 42.0, fatigueDays: Double = 7.0): List<LoadDay> {
        if (loads.isEmpty()) return emptyList()
        val byDay = loads.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
        val start = byDay.keys.min()
        var fit = 0.0
        var fat = 0.0
        var fitSeen = 0.0
        var fatSeen = 0.0
        val out = ArrayList<LoadDay>()
        for (d in start..today) {
            val l = byDay[d] ?: 0.0
            fit += (l - fit) / fitnessDays
            fat += (l - fat) / fatigueDays
            fitSeen += (1 - fitSeen) / fitnessDays
            fatSeen += (1 - fatSeen) / fatigueDays
            out += LoadDay(d, l, fit / fitSeen, fat / fatSeen)
        }
        return out
    }

    /** Days of history the model needs before its reading means much: four weeks to know what's usual. */
    const val BASELINE_DAYS = 28

    /** The part worth drawing. Before there's a baseline, an average of a day or two is just that session, and shows as a spike. */
    fun settled(days: List<LoadDay>): List<LoadDay> = days.drop(BASELINE_DAYS)

    /**
     * The days up to the start of [today]: what you carry into it. Form is always read this way (as
     * TrainingPeaks does), so a day that isn't over never looks like a rest day.
     */
    fun carriedInto(days: List<LoadDay>, today: Long): List<LoadDay> = days.filter { it.day < today }

    /** Form relative to fitness, or null until there's enough history. */
    fun formRatio(days: List<LoadDay>): Double? {
        val day = days.lastOrNull() ?: return null
        if (days.size < BASELINE_DAYS || day.fitness < 1.0) return null
        return day.form / day.fitness
    }

    enum class Form { HEAVY, HARD, BALANCED, FRESH }

    /**
     * How you carry your load, or null until there's enough history. The first three compare fatigue
     * with fitness. Heavy also asks for more fatigue than your own weeks usually reach: someone
     * training once a week is far above their average the day after, every week, and that's normal.
     */
    fun form(days: List<LoadDay>): Form? {
        val r = formRatio(days) ?: return null
        // The month before this last week. The first two weeks are left out, while the average settles.
        val usualPeak = days.drop(14).dropLast(7).takeLast(28).maxOfOrNull { it.fatigue }
        return when {
            r < -0.3 && (usualPeak == null || days.last().fatigue > usualPeak * 1.1) -> Form.HEAVY
            r < -0.1 -> Form.HARD
            r <= 0.15 -> Form.BALANCED
            else -> Form.FRESH
        }
    }

    /** Plain-language reading of [form]. */
    fun formLabel(days: List<LoadDay>): String = when (form(days)) {
        Form.HEAVY -> "Heavy fatigue: a lighter few days would help"
        Form.HARD -> "Training hard: fatigue above fitness"
        Form.BALANCED -> "Balanced"
        Form.FRESH -> "Fresh: fatigue has cleared"
        null -> (BASELINE_DAYS - days.size).let { left ->
            if (left > 0) "Building a baseline: about $left more ${if (left == 1) "day" else "days"}" else "Building a baseline"
        }
    }

    /**
     * Load in a usual week: the middle one of the last eight full weeks before [monday], so one holiday or
     * one huge week doesn't move it. Null until there are three.
     */
    fun usualWeek(loads: List<Pair<Long, Double>>, monday: Long): Double? {
        val first = loads.minOfOrNull { it.first } ?: return null
        val weeks = (1L..8L).map { monday - 7 * it }.filter { it >= first - 6 }.map { w -> loads.filter { it.first in w..w + 6 }.sumOf { it.second } }
        return if (weeks.size < 3) null else Readiness.median(weeks)?.takeIf { it > 0 }
    }

    // ---------- Sleep ----------

    data class SleepStats(val nights: Int, val avgHours: Double, val debtHours: Double, val bedSpreadMin: Double?, val wakeSpreadMin: Double?)

    /** Over the [days] calendar days up to [today] (nights that weren't logged are left out, not guessed). */
    fun sleepStats(nights: List<Night>, needHours: Double, today: Long, days: Int = 7, zone: ZoneId = ZoneId.systemDefault()): SleepStats? {
        val recent = nights.filter { it.day in (today - days + 1)..today }
        if (recent.isEmpty()) return null
        val hours = recent.map { it.hours }
        // A balance over the week: a long night pays back a short one, but you can't bank ahead.
        val debt = hours.sumOf { needHours - it }.coerceAtLeast(0.0)
        fun clockMin(t: Long, pivotHour: Int): Double {
            // Minutes after a pivot hour so a bedtime of 23:30 and 00:30 are 60 min apart, not 23 h.
            val c = Instant.ofEpochMilli(t).atZone(zone).toLocalTime()
            return ((c.hour * 60 + c.minute - pivotHour * 60 + 1440) % 1440).toDouble()
        }
        fun spread(xs: List<Double>): Double? {
            if (xs.size < 3) return null
            val mean = xs.average()
            return sqrt(xs.sumOf { (it - mean) * (it - mean) } / (xs.size - 1))
        }
        return SleepStats(
            nights = recent.size,
            avgHours = hours.average(),
            debtHours = debt,
            bedSpreadMin = spread(recent.map { clockMin(it.bedAt, 12) }),
            wakeSpreadMin = spread(recent.map { clockMin(it.wakeAt, 0) }),
        )
    }

    // ---------- Strength trend ----------

    data class Trend(val recentBest: Double, val priorBest: Double?, val changePct: Double?, val plateau: Boolean, val sessions: Int)

    /** [sessions]: day to best e1RM that session. Compares the last 4 weeks with the 4 before. */
    fun strengthTrend(sessions: List<Pair<Long, Double>>, today: Long): Trend? {
        val recent = sessions.filter { it.first > today - 28 && it.first <= today }
        if (recent.isEmpty()) return null
        val prior = sessions.filter { it.first > today - 56 && it.first <= today - 28 }
        val recentBest = recent.maxOf { it.second }
        val priorBest = prior.maxOfOrNull { it.second }
        val change = priorBest?.takeIf { it > 0 }?.let { (recentBest - it) / it * 100 }
        // Flag only with enough evidence: 3+ sessions in each window and under 1% gain.
        val plateau = change != null && recent.size >= 3 && prior.size >= 3 && change < 1.0
        return Trend(recentBest, priorBest, change, plateau, recent.size)
    }
}
