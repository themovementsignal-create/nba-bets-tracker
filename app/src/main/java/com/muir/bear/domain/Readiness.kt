package com.muir.bear.domain

/**
 * A plain daily readiness call built from simple, explainable signals. Each signal is good,
 * neutral or poor, with its reason; the result is never a made-up score.
 *  - Last night's sleep vs your own typical (median of the previous 14 nights) and an absolute floor.
 *  - Sleep debt over the week.
 *  - Morning check-in (energy, soreness).
 *  - Form from the fitness/fatigue model.
 *  - Active niggles.
 *  - HRV (when measured): this week's average against your normal range ([HrvTrend]).
 */
object Readiness {
    enum class Level { GOOD, NEUTRAL, POOR }

    /** What Bear looks at, in the order Today shows it. */
    enum class Part(val label: String) { SLEEP("Sleep"), ENERGY("Energy"), SORENESS("Soreness"), LOAD("Load"), HRV("HRV week"), NIGGLES("Niggles") }

    data class Signal(val level: Level, val reason: String, val part: Part)

    /** One part at a glance. [level] and [value] are null while there's nothing to go on; [reasons] are the signals behind it. */
    data class Reading(val part: Part, val value: String?, val level: Level?, val reasons: List<String>)
    data class Result(val call: String, val signals: List<Signal>)

    data class Inputs(
        val lastNightHours: Double? = null,
        val typicalHours: Double? = null,
        val debtHours: Double? = null,
        val energy: Int? = null,
        val soreness: Int? = null,
        val form: Insights.Form? = null,
        val niggles: List<Pair<String, Int>> = emptyList(),
        val hrv: HrvTrend.Status? = null,
    )

    fun median(xs: List<Double>): Double? = if (xs.isEmpty()) null else xs.sorted().let { s ->
        if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }

    fun signals(i: Inputs): List<Signal> {
        val out = mutableListOf<Signal>()
        i.lastNightHours?.let { h ->
            val t = i.typicalHours
            out += when {
                h < 6.0 -> Signal(Level.POOR, "Short night: %.1f h".format(h), Part.SLEEP)
                t != null && h < t - 1.0 -> Signal(Level.POOR, "%.1f h sleep, an hour+ under your usual %.1f h".format(h, t), Part.SLEEP)
                t != null && h >= t - 0.25 -> Signal(Level.GOOD, "%.1f h sleep, at or above your usual".format(h), Part.SLEEP)
                else -> Signal(Level.NEUTRAL, "%.1f h sleep".format(h), Part.SLEEP)
            }
        }
        i.debtHours?.let { d -> if (d >= DEBT_H) out += Signal(Level.POOR, "Sleep debt this week: %.1f h".format(d), Part.SLEEP) }
        i.energy?.let { e ->
            out += when {
                e <= 2 -> Signal(Level.POOR, "Energy $e/5", Part.ENERGY)
                e >= 4 -> Signal(Level.GOOD, "Energy $e/5", Part.ENERGY)
                else -> Signal(Level.NEUTRAL, "Energy $e/5", Part.ENERGY)
            }
        }
        i.soreness?.let { s -> if (s >= 4) out += Signal(Level.POOR, "Soreness $s/5", Part.SORENESS) else if (s <= 2) out += Signal(Level.GOOD, "Little soreness ($s/5)", Part.SORENESS) }
        when (i.form) {
            Insights.Form.HEAVY -> out += Signal(Level.POOR, "Heavy recent training load", Part.LOAD)
            Insights.Form.FRESH -> out += Signal(Level.GOOD, "Fatigue has cleared", Part.LOAD)
            else -> {}
        }
        i.niggles.filter { it.second >= 5 }.forEach { (where, sev) -> out += Signal(Level.POOR, "$where niggle $sev/10", Part.NIGGLES) }
        i.hrv?.let { out += hrvSignal(it) }
        return out
    }

    fun hrvSignal(s: HrvTrend.Status): Signal = when (s.level) {
        HrvTrend.Level.LOW -> Signal(Level.POOR, "HRV this week is below your normal", Part.HRV)
        HrvTrend.Level.HIGH -> Signal(Level.NEUTRAL, "HRV this week is above your normal", Part.HRV)
        HrvTrend.Level.NORMAL -> Signal(Level.GOOD, "HRV this week is in your normal range", Part.HRV)
    }

    /** A week this many hours short of your need counts against you. */
    private const val DEBT_H = 5.0

    fun loadLevel(form: Insights.Form): Level = when (form) {
        Insights.Form.HEAVY -> Level.POOR
        Insights.Form.HARD -> Level.NEUTRAL
        Insights.Form.BALANCED, Insights.Form.FRESH -> Level.GOOD
    }

    /** The last week's sleep against what you need. */
    fun sleepLevel(s: Insights.SleepStats, needHours: Double): Level =
        if (s.debtHours >= DEBT_H) Level.POOR else if (s.avgHours >= needHours - 0.25) Level.GOOD else Level.NEUTRAL

    /** All six parts, each at the level of its worst signal. The parts that give no signal still show where they stand. */
    fun board(i: Inputs): List<Reading> {
        val by = signals(i).groupBy { it.part }
        fun read(part: Part, value: String?, quiet: Level = Level.NEUTRAL) = by[part].orEmpty().let { s ->
            Reading(part, value, if (value == null) null else s.maxOfOrNull { it.level } ?: quiet, s.map { it.reason })
        }
        val niggle = i.niggles.maxOfOrNull { it.second } ?: 0
        return listOf(
            read(Part.SLEEP, i.lastNightHours?.let { "%.1f h".format(it) } ?: i.debtHours?.takeIf { it >= DEBT_H }?.let { "%.1f h short".format(it) }),
            read(Part.ENERGY, i.energy?.let { "$it of 5" }),
            read(Part.SORENESS, i.soreness?.let { "$it of 5" }),
            read(Part.LOAD, i.form?.name?.lowercase()?.replaceFirstChar { it.uppercase() }, i.form?.let { loadLevel(it) } ?: Level.NEUTRAL),
            read(Part.HRV, i.hrv?.level?.name?.lowercase()?.replaceFirstChar { it.uppercase() }),
            read(Part.NIGGLES, if (niggle >= 5) "$niggle of 10" else if (niggle > 0) "Mild" else "None", if (niggle > 0) Level.NEUTRAL else Level.GOOD),
        )
    }

    fun assess(i: Inputs): Result? {
        val s = signals(i)
        if (s.size < 2) return null
        val poor = s.count { it.level == Level.POOR }
        val good = s.count { it.level == Level.GOOD }
        val call = when {
            poor >= 2 -> "Go easy"
            poor == 1 -> "Steady"
            good >= 1 -> "Ready"
            else -> "Steady"
        }
        return Result(call, s.sortedBy { it.level.ordinal.let { o -> if (o == 2) -1 else o } })
    }
}
