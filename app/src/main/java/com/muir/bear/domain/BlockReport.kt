package com.muir.bear.domain

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/**
 * A training-block report as plain Markdown: the program as it stands, every strength session,
 * progress per exercise, conditioning, and recovery (sleep, HRV, bodyweight, check-ins, niggles).
 * Written to be pasted into a chat with Claude to review the block and plan the next one, so it
 * states its units and scales and ends, optionally, with the template format Bear can import.
 *
 * Pure formatting: the app gathers the data (io/ReportData.kt) and hands it over in these shapes.
 */
object BlockReport {
    data class PlanItem(val exercise: String, val sets: Int, val target: String, val restSeconds: Int, val superset: String = "", val warmup: Boolean = false)
    data class Plan(val name: String, val notes: String, val items: List<PlanItem>, val activity: Boolean = false)

    /** [text] already reads like "100 kg × 5"; [score] is the exercise's progress measure (est. 1RM, seconds…). */
    data class DoneSet(val text: String, val score: Double, val rpe: Double? = null, val warmup: Boolean = false, val kind: String = "")
    data class DoneExercise(val name: String, val type: String, val sets: List<DoneSet>, val muscles: List<String> = emptyList(), val secondary: List<String> = emptyList())
    data class Session(val day: LocalDate, val name: String, val minutes: Int?, val rpe: Int?, val notes: String, val exercises: List<DoneExercise>)
    data class Other(val day: LocalDate, val title: String, val minutes: Int, val rpe: Int?, val notes: String = "")
    data class CheckIn(val day: LocalDate, val sleep: Int, val soreness: Int, val energy: Int)
    data class Niggle(val day: LocalDate, val where: String, val severity: Int, val notes: String = "")

    data class Input(
        val start: LocalDate,
        val end: LocalDate,
        val plans: List<Plan> = emptyList(),
        val sessions: List<Session> = emptyList(),
        val other: List<Other> = emptyList(),
        /** Hours slept per night, keyed by the morning you woke. */
        val sleepHours: List<Pair<LocalDate, Double>> = emptyList(),
        /** Morning RMSSD (ms). */
        val hrv: List<Pair<LocalDate, Double>> = emptyList(),
        val bodyweight: List<Pair<LocalDate, Double>> = emptyList(),
        val bodyweightTarget: Double? = null,
        val checkIns: List<CheckIn> = emptyList(),
        val niggles: List<Niggle> = emptyList(),
        val steps: List<Pair<LocalDate, Int>> = emptyList(),
        val proteinPerDay: List<Pair<LocalDate, Int>> = emptyList(),
        val proteinTarget: Int? = null,
        val sessionsPerMonthTarget: Int? = null,
        /** The block's main lifts, by name. */
        val mainLifts: List<String> = emptyList(),
        /** Muscles being pushed (names from [Muscles.all]) and the hard sets a week aimed for. */
        val push: List<String> = emptyList(),
        val pushTarget: Int = WeekPlan.TARGET,
        /** Each exercise's line over the period and whether it moved, by name ([LiftTrend.block]). Worked out from the set scores when it isn't here. */
        val blocks: Map<String, LiftTrend.Block> = emptyMap(),
        /** Ends with a request for the next block and the JSON format Bear imports. */
        val askForNextBlock: Boolean = true,
    )

    private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
    private val dayYearFmt = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)
    private fun d(day: LocalDate) = day.format(dayFmt)
    private fun f(x: Double) = Calc.fmt(Calc.round2(x))
    private fun f1(x: Double) = String.format(Locale.UK, "%.1f", x)
    private fun clock(seconds: Int) = "%d:%02d".format(seconds / 60, seconds % 60)

    fun build(i: Input): String = buildString {
        val days = ChronoUnit.DAYS.between(i.start, i.end) + 1
        val weeks = days / 7.0
        val sessions = i.sessions.filter { it.day in i.start..i.end }.sortedBy { it.day }
        val other = i.other.filter { it.day in i.start..i.end }.sortedBy { it.day }

        appendLine("# Bear training report")
        appendLine()
        appendLine("Period: ${i.start.format(dayYearFmt)} – ${i.end.format(dayYearFmt)} ($days ${if (days == 1L) "day" else "days"}, ${f1(weeks)} weeks).")
        appendLine("Exported from Bear, my training log, to review this block and plan the next one.")
        appendLine("Units: kg, metres, seconds. Set RPE is 6–10 (10 = nothing left); session RPE is 1–10. Est. 1RM uses the Epley formula. Warm-up sets are marked W and left out of progress.")
        appendLine()

        // ---------- Summary ----------
        appendLine("## Summary")
        val minutes = sessions.mapNotNull { it.minutes }
        val rpes = sessions.mapNotNull { it.rpe }
        append("- Strength sessions: ${sessions.size}")
        if (weeks >= 1) append(" (${f1(sessions.size / weeks)} a week)")
        if (minutes.isNotEmpty()) append(", average ${minutes.average().roundToInt()} min")
        if (rpes.isNotEmpty()) append(", average session RPE ${f1(rpes.average())}")
        appendLine()
        i.sessionsPerMonthTarget?.let { appendLine("- Target: $it training sessions a month (${f1(it * 12 / 52.0)} a week)") }
        if (other.isNotEmpty()) {
            val byTitle = other.groupBy { it.title }.entries.sortedByDescending { it.value.size }
                .joinToString(", ") { (t, l) -> "$t ×${l.size}" }
            appendLine("- Other sessions: ${other.size}, ${other.sumOf { it.minutes }} min in all ($byTitle)")
        }
        val sleep = i.sleepHours.filter { it.first in i.start..i.end }
        if (sleep.isNotEmpty()) appendLine("- Sleep: average ${f1(sleep.map { it.second }.average())} h over ${sleep.size} nights")
        firstLast(i.hrv, i)?.let { (a, b) -> appendLine("- Morning HRV (RMSSD): ${a.roundToInt()} → ${b.roundToInt()} ms (first week vs last week average)") }
        firstLast(i.bodyweight, i)?.let { (a, b) ->
            append("- Bodyweight: ${f1(a)} → ${f1(b)} kg (first week vs last week average)")
            i.bodyweightTarget?.let { append(", target ${f(it)} kg") }
            appendLine()
        }
        appendLine()

        // ---------- Main lifts ----------
        if (i.mainLifts.isNotEmpty()) {
            appendLine("## Main lifts")
            appendLine("The few lifts this block is judged on. The change runs along the line through every session; \"no clear change\" means it's within that lift's usual ups and downs.")
            for (l in highlights(i).main) {
                val n = l.points.size
                append("- ${l.name}: ").append(if (n == 0) "not done" else if (n == 1) "1 session" else "$n sessions")
                if (n > 0 && weeks >= 2) append(", ${f1(n / weeks)} a week")
                l.pct?.let { append(", ${signed(it)} (").append(moved(l.verdict)).append(")") }
                appendLine()
            }
            appendLine()
        }

        // ---------- Week by week ----------
        val weekStarts = generateSequence(Calc.mondayOf(i.start)) { it.plusWeeks(1) }.takeWhile { it <= i.end }.toList()
        if (weekStarts.size > 1) {
            appendLine("## Week by week")
            appendLine("| Week of | Strength | Other | Load (RPE × min) | Hard sets | Sleep (h) |")
            appendLine("|---|---|---|---|---|---|")
            val loads = TrainingLoad.daily(sessions.map { TrainingLoad.Session(it.day.toEpochDay(), it.minutes ?: 0, it.rpe) })
            for (w in weekStarts) {
                val range = maxOf(w, i.start)..minOf(w.plusDays(6), i.end)
                val s = sessions.filter { it.day in range }
                val o = other.filter { it.day in range }
                val load = loads.filter { LocalDate.ofEpochDay(it.first) in range }.sumOf { it.second }.roundToInt() + o.sumOf { (it.rpe ?: 0) * it.minutes }
                val hard = s.sumOf { ses -> ses.exercises.sumOf { e -> e.sets.count { isHard(it) } } }
                val sl = sleep.filter { it.first in range }.map { it.second }
                appendLine("| ${d(w)} | ${s.size} | ${o.size} | ${if (load > 0) load else "—"} | $hard | ${if (sl.isNotEmpty()) f1(sl.average()) else "—"} |")
            }
            appendLine()
        }

        // ---------- The program ----------
        if (i.plans.isNotEmpty()) {
            appendLine("## Current program (templates as they stand today)")
            for (p in i.plans) {
                appendLine("### ${p.name}")
                if (p.notes.isNotBlank()) appendLine(p.notes.trim())
                if (p.activity) appendLine("- Basketball or conditioning day (logged as an activity)")
                for (item in p.items) {
                    append("- ")
                    if (item.warmup) append("(warm-up) ")
                    if (item.superset.isNotBlank()) append("[superset ${item.superset}] ")
                    append(item.exercise).append(" — ").append(item.sets).append(" × ").append(item.target.ifBlank { "?" })
                    if (item.restSeconds > 0) append(" · rest ${clock(item.restSeconds)}")
                    appendLine()
                }
                appendLine()
            }
        }

        // ---------- Progress per exercise ----------
        if (sessions.isNotEmpty()) {
            appendLine("## Progress per exercise")
            appendLine("Each line is one session: the sets done, then the best set measure.")
            appendLine()
            val byExercise = linkedMapOf<String, MutableList<Pair<LocalDate, DoneExercise>>>()
            sessions.forEach { s -> s.exercises.forEach { e -> byExercise.getOrPut(e.name) { mutableListOf() } += s.day to e } }
            for ((name, list) in byExercise.entries.sortedByDescending { it.value.size }) {
                val type = list.first().second.type
                appendLine("### $name · ${list.size} ${if (list.size == 1) "session" else "sessions"}")
                val bests = list.mapNotNull { (_, e) -> e.sets.filter { !it.warmup }.maxOfOrNull { it.score }?.takeIf { it > 0 } }
                if (bests.size >= 2) {
                    val a = bests.first(); val b = bests.last()
                    val pct = if (a > 0) " (${if (b >= a) "+" else ""}${((b - a) / a * 100).roundToInt()}%)" else ""
                    appendLine("${measure(type)}: ${f(a)} → ${f(b)}$pct; best ${f(bests.max())}")
                } else if (bests.size == 1) appendLine("${measure(type)}: ${f(bests.first())}")
                for ((day, e) in list) {
                    val sets = e.sets.joinToString(", ") { s ->
                        buildString {
                            if (s.warmup) append("W ")
                            append(s.text)
                            if (s.kind.isNotBlank() && s.kind != "W") append(" (${kindLabel(s.kind)})")
                            s.rpe?.let { append(" @${Calc.fmt(it)}") }
                        }
                    }
                    appendLine("- ${d(day)}: $sets")
                }
                appendLine()
            }

            // ---------- Volume per muscle ----------
            val volume = hardSets(sessions, i)
            if (volume.isNotEmpty()) {
                appendLine("## Hard sets per muscle, average per week")
                appendLine("A hard set is a working set at RPE 7+ (or with no RPE logged); a secondary muscle counts half.")
                val perWeek = maxOf(weeks, 1.0)
                appendLine(volume.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${f1(it.value / perWeek)}" })
                if (i.push.isNotEmpty()) appendLine("Pushed this block, aiming for ${i.pushTarget} a week: " + i.push.joinToString(", ") { "$it (${f1((volume[it] ?: 0.0) / perWeek)})" })
                appendLine()
            }

            // ---------- Sessions ----------
            appendLine("## Sessions")
            for (s in sessions) {
                append("- ${d(s.day)} · ${s.name}")
                s.minutes?.let { append(" · $it min") }
                s.rpe?.let { append(" · RPE $it") }
                append(" · ").append(s.exercises.joinToString(", ") { it.name })
                if (s.notes.isNotBlank()) append(" · Notes: ").append(s.notes.trim().replace('\n', ' '))
                appendLine()
            }
            appendLine()
        }

        if (other.isNotEmpty()) {
            appendLine("## Conditioning, basketball and other sessions")
            for (o in other) {
                append("- ${d(o.day)} · ${o.title} · ${o.minutes} min")
                o.rpe?.let { append(" · RPE $it") }
                if (o.notes.isNotBlank()) append(" · ").append(o.notes.trim().replace('\n', ' '))
                appendLine()
            }
            appendLine()
        }

        // ---------- Recovery ----------
        val checkIns = i.checkIns.filter { it.day in i.start..i.end }
        val niggles = i.niggles.filter { it.day in i.start..i.end }.sortedBy { it.day }
        val steps = i.steps.filter { it.first in i.start..i.end && it.second > 0 }
        val protein = i.proteinPerDay.filter { it.first in i.start..i.end && it.second > 0 }
        if (checkIns.isNotEmpty() || niggles.isNotEmpty() || steps.isNotEmpty() || protein.isNotEmpty() || sleep.isNotEmpty()) {
            appendLine("## Recovery and habits")
            if (sleep.isNotEmpty()) {
                val h = sleep.map { it.second }
                appendLine("- Sleep: ${sleep.size} nights logged, average ${f1(h.average())} h, shortest ${f1(h.min())} h; ${h.count { it < 6.5 }} nights under 6.5 h")
            }
            if (checkIns.isNotEmpty()) {
                appendLine(
                    "- Morning check-ins (${checkIns.size}, 1–5): sleep ${f1(checkIns.map { it.sleep }.average())}, " +
                        "soreness ${f1(checkIns.map { it.soreness }.average())} (5 = very sore), energy ${f1(checkIns.map { it.energy }.average())}",
                )
            }
            if (steps.isNotEmpty()) appendLine("- Steps: average ${steps.map { it.second }.average().roundToInt()} a day over ${steps.size} days")
            if (protein.isNotEmpty()) {
                append("- Protein: average ${protein.map { it.second }.average().roundToInt()} g on ${protein.size} logged days")
                i.proteinTarget?.let { t -> append(", target $t g reached on ${protein.count { it.second >= t }} days") }
                appendLine()
            }
            if (niggles.isNotEmpty()) {
                appendLine("- Niggles (severity 0–10):")
                niggles.forEach { n -> appendLine("  - ${d(n.day)} · ${n.where} · ${n.severity}/10" + if (n.notes.isNotBlank()) " · ${n.notes.trim().replace('\n', ' ')}" else "") }
            }
            appendLine()
        }

        if (i.askForNextBlock) {
            appendLine("## For the next block")
            appendLine("Please review this block: what progressed, what stalled, how the volume and recovery look, and anything to change. Then suggest the next block.")
            appendLine()
            append("What I'd like the plan to follow, from current research: the three or four main lifts that matter most in more than one session, so each comes up as near twice a week as my pace allows")
            if (weeks >= 2 && sessions.isNotEmpty()) append(" (I average ${f1(sessions.size / weeks)} strength sessions a week)")
            appendLine("; those lifts early in the session, with some sets at 80% of 1RM or more; 2 to 3 minutes' rest on them and about 90 seconds on smaller lifts.")
            appendLine()
            appendLine("If you write the new program as JSON in this shape, I can import it straight into Bear (Train › Import templates):")
            appendLine()
            appendLine("```json")
            appendLine(IMPORT_EXAMPLE)
            appendLine("```")
            appendLine("type is reps, time or distance; reps_min/reps_max, seconds or metres set the target; rest_s is the rest in seconds; warmup marks prep work; main marks the 6 to 8 lifts the block is judged on, so keep those in it throughout; push names two or three muscles to bring to 10 or more hard sets a week (${Muscles.all.joinToString(", ")}); exercises sharing a superset letter are done back to back. Use exercise names from the report where they stay the same, so history carries over.")
        }
    }.trimEnd() + "\n"

    /** What the report leads with on screen: the few numbers that matter when planning the next block. */
    data class Highlights(
        val weeks: Double,
        val sessions: Int,
        val sessionsPerWeek: Double,
        /** Biggest rise in an exercise's best set over the period (needs 2+ sessions). */
        val bestGain: Pair<String, Int>?,
        /** An exercise done 3+ times that isn't rising. */
        val stalled: Pair<String, Int>?,
        val sleepHours: Double?,
        /** Every exercise done 2+ times, most often first. Main lifts are in [main] instead. */
        val lifts: List<LiftChange> = emptyList(),
        /** The main lifts in your order, also the ones hardly done. */
        val main: List<LiftChange> = emptyList(),
        val pushed: List<Pushed> = emptyList(),
    )

    /** [points]: day to best set. [pct]: along the line through them, null with fewer than two. [verdict]: see [LiftTrend.move]. */
    data class LiftChange(val name: String, val points: List<Pair<Long, Double>>, val pct: Int?, val verdict: LiftTrend.Verdict)

    /** A pushed muscle's hard sets a week over the period. */
    data class Pushed(val muscle: String, val perWeek: Double, val target: Int)

    fun highlights(i: Input): Highlights {
        val days = ChronoUnit.DAYS.between(i.start, i.end) + 1
        val weeks = days / 7.0
        val sessions = i.sessions.filter { it.day in i.start..i.end }.sortedBy { it.day }
        // Best working-set score per session, per exercise, in date order.
        val bests = linkedMapOf<String, MutableList<Double>>()
        val daysOf = hashMapOf<String, MutableList<Long>>()
        for (s in sessions) for (e in s.exercises) {
            val b = e.sets.filter { !it.warmup }.maxOfOrNull { it.score }?.takeIf { it > 0 } ?: continue
            bests.getOrPut(e.name) { mutableListOf() } += b
            daysOf.getOrPut(e.name) { mutableListOf() } += s.day.toEpochDay()
        }
        fun change(name: String): LiftChange {
            val (points, move) = i.blocks[name] ?: daysOf[name].orEmpty().zip(bests[name].orEmpty()).let { LiftTrend.Block(it, LiftTrend.move(it)) }
            return LiftChange(name, points, move?.pct?.roundToInt(), move?.verdict ?: LiftTrend.Verdict.NEW)
        }
        val changes = bests.filterValues { it.size >= 2 }.keys.map(::change)
        val change = changes.mapNotNull { c -> c.pct?.let { c.name to it } }.toMap()
        val gain = change.filterValues { it > 0 }.maxByOrNull { it.value }?.toPair()
        val stalled = bests.filter { (n, v) -> v.size >= 3 && (change[n] ?: 0) <= 0 }
            .maxByOrNull { it.value.size }?.let { it.key to it.value.size }
        val sleep = i.sleepHours.filter { it.first in i.start..i.end }.map { it.second }
        return Highlights(
            weeks = weeks,
            sessions = sessions.size,
            sessionsPerWeek = if (weeks >= 1) sessions.size / weeks else sessions.size.toDouble(),
            bestGain = gain,
            stalled = stalled,
            sleepHours = sleep.takeIf { it.isNotEmpty() }?.average(),
            lifts = changes.filter { it.pct != null && it.name !in i.mainLifts }.sortedByDescending { it.points.size },
            main = i.mainLifts.map(::change),
            pushed = i.push.map { m -> Pushed(m, (hardSets(sessions, i)[m] ?: 0.0) / maxOf(weeks, 1.0), i.pushTarget) },
        )
    }

    /** The template format TemplateImport reads ("bear-program/1"), as a short example. */
    const val IMPORT_EXAMPLE = """{
  "format": "bear-program/1",
  "program": { "name": "Block 2", "weeks": 6, "notes": "Why the block is built this way", "push": ["lats", "hamstrings"] },
  "routines": [
    {
      "name": "Session 1 · Lower",
      "exercises": [
        { "order": 1, "name": "Back Squat", "type": "reps", "sets": 4, "reps_min": 4, "reps_max": 6, "load_kg": 100, "rest_s": 180, "main": true, "progression": "+2.5 kg when all sets hit 6" },
        { "order": 2, "name": "Copenhagen Plank", "type": "time", "sets": 3, "seconds": 30, "per_side": true, "rest_s": 60, "superset": "A" },
        { "order": 3, "name": "Assault Bike", "type": "time", "sets": 8, "seconds": 15, "rest_s": 45 }
      ]
    }
  ]
}"""

    private fun hardSets(sessions: List<Session>, i: Input): Map<String, Double> = Insights.setsPerMuscle(
        sessions.flatMap { s -> s.exercises.flatMap { e -> e.sets.map { Insights.SetForVolume(s.day.toEpochDay(), e.muscles, e.secondary, it.rpe, it.warmup) } } },
        i.start.toEpochDay(), i.end.toEpochDay(),
    )

    /** "+4%", "-2%", and plain "0%". */
    fun signed(pct: Int): String = if (pct == 0) "0%" else "%+d%%".format(Locale.UK, pct)

    /** What a main lift did over the block, in words. */
    fun moved(v: LiftTrend.Verdict): String = when (v) {
        LiftTrend.Verdict.UP -> "moved up"
        LiftTrend.Verdict.DOWN -> "went down"
        LiftTrend.Verdict.STEADY -> "no clear change"
        LiftTrend.Verdict.NEW -> "too few sessions to say"
    }

    /** Hard set for the week table: a working set at RPE 7+ or with no RPE. */
    private fun isHard(s: DoneSet) = !s.warmup && (s.rpe == null || s.rpe >= 7.0)

    /** First-week vs last-week average of a daily series within the period (needs two weeks of data). */
    private fun firstLast(series: List<Pair<LocalDate, Double>>, i: Input): Pair<Double, Double>? {
        val inRange = series.filter { it.first in i.start..i.end }
        if (inRange.isEmpty() || ChronoUnit.DAYS.between(i.start, i.end) < 13) return null
        val first = inRange.filter { it.first <= i.start.plusDays(6) }.map { it.second }
        val last = inRange.filter { it.first >= i.end.minusDays(6) }.map { it.second }
        if (first.isEmpty() || last.isEmpty()) return null
        return first.average() to last.average()
    }

    private fun measure(type: String) = when (type) {
        TemplateImport.TIMED -> "Longest (s)"
        TemplateImport.LOAD_DISTANCE -> "Best load × distance (kg·m)"
        TemplateImport.FLOORS -> "Most floors"
        TemplateImport.BODYWEIGHT -> "Best set (as reps at bodyweight)"
        else -> "Best est. 1RM (kg)"
    }

    private fun kindLabel(k: String) = when (k) {
        "D" -> "drop"
        "F" -> "to failure"
        else -> k
    }
}
