package com.muir.bear.domain

import com.muir.bear.data.SetWithTime
import com.muir.bear.data.isWarmup
import com.muir.bear.domain.Strength.Lift
import kotlin.math.roundToInt

/** The fine print under a lift: what to load next, and the 1RM behind it. */
object NextLoad {
    /** How hard a working set should be: 8 is two reps left. */
    const val AIM = 8.0

    /** A 1RM older than this says little about today. */
    private const val FRESH_MS = 42 * 86_400_000L

    /** Your 1RM estimate from the latest session with rated sets, if that's in the last six weeks. [history]: newest first. */
    fun form(history: List<SetWithTime>, now: Long): Double? {
        val rated = history.filter { it.startedAt >= now - FRESH_MS && !it.set.isWarmup && it.set.rpe != null }
        val last = rated.firstOrNull()?.set?.workoutId
        return rated.filter { it.set.workoutId == last }
            .maxOfOrNull { it.set.asLift().let { l -> Strength.e1rm(l.weightKg, l.reps, l.rpe) } }?.takeIf { it > 0 }
    }

    /** [direction]: 1 when it's more than [planned][advise], −1 when it's less, 0 about the same. */
    data class Advice(val kg: Double, val reps: Int, val fromToday: Boolean, val direction: Int)

    /**
     * [form]: estimated 1RM from your last rated session. [today]: this session's working sets of the
     * lift, in the order you did them; once one is rated, the latest rated one decides, because it
     * says how today is going. [planned]: the weight now in the next set's box.
     */
    fun advise(form: Double?, today: List<Lift>, reps: Int?, planned: Double?): Advice? {
        if (reps == null) return null
        val now = today.lastOrNull { it.rpe != null && Strength.e1rm(it.weightKg, it.reps, it.rpe) > 0 }
        val e1rm = now?.let { Strength.e1rm(it.weightKg, it.reps, it.rpe) } ?: form ?: return null
        val kg = Strength.suggestedLoad(e1rm, reps, AIM)?.takeIf { it > 0 } ?: return null
        val direction = if (planned == null || planned <= 0) 0 else (kg - planned).let { if (it > 1) 1 else if (it < -1) -1 else 0 }
        return Advice(kg, reps, now != null, direction)
    }

    /** [now] is set when a set today went past [standing]. */
    data class OneRm(val standing: Int, val now: Int?)

    /** Your 1RM estimate in whole kilos. One tired set doesn't lower it; a better one today moves it up. */
    fun oneRm(form: Double?, today: List<Lift>): OneRm? {
        val best = today.maxOfOrNull { Strength.e1rm(it.weightKg, it.reps, it.rpe) }?.takeIf { it > 0 }
        if (form == null) return best?.let { OneRm(it.roundToInt(), null) }
        return OneRm(form.roundToInt(), best?.roundToInt()?.takeIf { it > form.roundToInt() })
    }
}
