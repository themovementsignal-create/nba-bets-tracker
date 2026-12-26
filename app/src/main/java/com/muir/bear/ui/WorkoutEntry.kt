package com.muir.bear.ui

import com.muir.bear.data.Exercise
import com.muir.bear.data.ExerciseType
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.Calc
import com.muir.bear.domain.NextLoad
import com.muir.bear.domain.WorkoutFlow
import com.muir.bear.domain.asLift
import com.muir.bear.domain.beats
import com.muir.bear.domain.bestBefore
import com.muir.bear.domain.describePlan
import com.muir.bear.domain.describeSet
import com.muir.bear.domain.filled
import com.muir.bear.domain.lastSession
import com.muir.bear.domain.recordIn
import com.muir.bear.domain.setScore
import com.muir.bear.domain.targetNumber
import com.muir.bear.domain.targetWords

/** What earlier sessions say about an exercise. Read once when it joins the workout. */
internal class Past(val history: List<SetWithTime>, type: String, bodyKg: Double, now: Long) {
    val previous: List<WorkoutSet> = lastSession(history)
    val best: Double = bestBefore(type, history, bodyKg)
    val form: Double? = if (type == ExerciseType.WEIGHT_REPS) NextLoad.form(history, now) else null
}

/** One exercise in this workout, with everything its card shows. The sums are all in domain/. */
internal class Entry(val exercise: Exercise, val sets: List<WorkoutSet>, val past: Past, private val bodyKg: Double) {
    val id: Long = sets.minOf { it.id }
    val order: Int = sets.first().exerciseOrder
    val letter: String = sets.first().superset
    val type: String = exercise.type
    val name: String = exercise.name
    val group = WorkoutFlow.Group(id, letter, sets.map { it.completed })
    val working = sets.filter { !it.isWarmup }
    private val previous = past.previous

    /** "1", "2D", or "W" for a warm-up. */
    val labels: List<String> = run {
        var n = 0
        sets.map { s -> if (s.isWarmup) "W" else { n++; "$n${s.kind}" } }
    }

    /** Last session's set to go with each of these; warm-ups have none. */
    val before: List<WorkoutSet?> = run {
        var n = 0
        sets.map { s -> if (s.isWarmup) null else previous.getOrNull(n++) ?: previous.lastOrNull() }
    }

    /** Each set with its empty boxes filled in, as ticking it would. */
    val shown: List<WorkoutSet> = buildList { sets.forEachIndexed { i, s -> add(s.filled(type, before[i], lastOrNull())) } }

    private val nextWork: Int? = sets.indices.firstOrNull { !sets[it].completed && !sets[it].isWarmup }

    /** The one target for every set, or the next set's when they differ. */
    val target: String = sets.map { it.target.trim() }.distinct().singleOrNull() ?: sets.firstOrNull { !it.completed }?.target?.trim().orEmpty()

    private val todayLifts = working.filter { it.completed }.map { it.asLift() }
    val advice: NextLoad.Advice? = nextWork?.takeIf { type == ExerciseType.WEIGHT_REPS }?.let { i ->
        NextLoad.advise(past.form, todayLifts, (targetNumber(sets[i].target)?.toInt() ?: previous.firstOrNull()?.reps), shown[i].weightKg)
    }
    val oneRm: NextLoad.OneRm? = if (type == ExerciseType.WEIGHT_REPS) NextLoad.oneRm(past.form, todayLifts) else null
    val nextKg: Double? = nextWork?.let { shown[it].weightKg }

    /** The set that beat everything before today. */
    val record: Long? = recordIn(type, sets, past.best, bodyKg)?.id

    fun beat(i: Int): Boolean = beats(type, sets[i], before[i], bodyKg)

    val best: WorkoutSet? = working.filter { it.completed }.maxByOrNull { setScore(type, it, bodyKg) }

    /** Today's best is more than last session's best. */
    val moved: Boolean = best != null && beats(type, best, previous.maxByOrNull { setScore(type, it, bodyKg) }, bodyKg)

    fun plan(i: Int): String = describePlan(type, shown[i])

    /** One line for an exercise that's waiting: "3 × 8-10 reps, try 50 kg". */
    val waitingLine: String = when {
        working.isEmpty() -> "Warm-up, " + count(sets.size, "set")
        else -> {
            val words = targetWords(type, target)
            val load = target.substringAfter(" · ", "").takeIf { "kg" in it } ?: advice?.let { "try ${Calc.fmt(it.kg)} kg" }
            (if (words.isEmpty()) count(working.size, "set") else "${working.size} × $words") + (load?.let { ", $it" } ?: "")
        }
    }

    val doneLine: String = when {
        working.isEmpty() -> "Warm-up, " + count(sets.size, "set")
        else -> count(working.size, "set") + (best?.let { ", best ${describeSet(type, it)}" } ?: "")
    }
}

internal fun count(n: Int, what: String) = "$n $what" + if (n == 1) "" else "s"
