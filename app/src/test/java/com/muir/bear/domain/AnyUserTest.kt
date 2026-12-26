package com.muir.bear.domain

import kotlin.math.roundToInt
import com.muir.bear.data.WorkoutSet
import com.muir.bear.data.SetWithTime
import com.muir.bear.data.ExerciseType
import com.muir.bear.domain.HrvTrend.Level
import com.muir.bear.domain.HrvTrend.Reading
import com.muir.bear.domain.Insights.Form
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * Bear's readings on hundreds of made-up people unlike each other. A rule that only suits one
 * person fails here: it must stay quiet when nothing has changed and speak up when something has.
 */
class AnyUserTest {
    /** Half a year of steady training, [perWeek] sessions on days that wander a little, loads ±20%. */
    private fun steady(perWeek: Int, r: Random, usual: Double): List<Pair<Long, Double>> =
        (0 until 26 * perWeek).map { (it * 7.0 / perWeek + r.nextGaussian() * 0.6).roundToLong().coerceIn(0, 181) }
            .map { it to usual * (1 + 0.2 * r.nextGaussian()).coerceAtLeast(0.3) }

    private fun formOn(loads: List<Pair<Long, Double>>, day: Long) = Insights.form(Insights.carriedInto(Insights.fitnessFatigue(loads, day), day))

    @Test fun steadyTrainingIsNeverCalledHeavyAndOverloadIs() {
        for (perWeek in 1..6) {
            var heavy = 0
            var mornings = 0
            var caught = 0
            var moderate = 0
            val people = 100
            for (p in 1..people) {
                val r = Random(p * 31L + perWeek)
                val usual = 100 + 500 * r.nextDouble()
                val loads = steady(perWeek, r, usual)
                for (d in 28L..181L) { mornings++; if (formOn(loads, d) == Form.HEAVY) heavy++ }
                // Then twice the sessions, a little harder, for a fortnight.
                val over = loads + (182L until 196L).filter { (it - 182) % 7 < perWeek }.flatMap { d -> List(2) { d to usual * 1.15 } }
                if ((184L..196L).any { formOn(over, it) == Form.HEAVY }) caught++
                // Or the same days, half as much again.
                val slots = (0 until perWeek).map { (it * 7.0 / perWeek).toLong() }
                val harder = loads + (182L until 196L).filter { (it - 182) % 7 in slots }.map { it to usual * 1.5 }
                if ((184L..196L).any { formOn(harder, it) == Form.HEAVY }) moderate++
            }
            val falsely = 100.0 * heavy / mornings
            println("training $perWeek a week: falsely heavy %.1f%%, overload caught $caught%%, +50%% caught $moderate%%".format(falsely))
            assertTrue("$perWeek a week: falsely heavy $falsely%", falsely < 3)
            assertTrue("$perWeek a week: caught $caught%", caught >= 95)
            if (perWeek > 1) assertTrue("$perWeek a week: +50% caught $moderate%", moderate >= 70)
        }
    }

    @Test fun hrvIsQuietWhenNothingChangesAndSeesARealDrop() {
        for (spread in listOf(0.08, 0.2, 0.4)) for (share in listOf(1.0, 0.7, 0.45)) {
            var low = 0
            var n = 0
            var caught = 0
            var people = 0
            for (p in 1..200) {
                val r = Random(p * 7L)
                val usual = 2.6 + 2.2 * r.nextDouble() // 13 to 120 ms
                val days = (0L until 90L).filter { r.nextDouble() < share }.map { Reading(it, exp(usual + spread * r.nextGaussian())) }
                for (d in 30L..89L) HrvTrend.status(days, d)?.let { n++; if (it.level == Level.LOW) low++ }
                val dropped = days.map { if (it.day >= 83) it.copy(rmssdMs = it.rmssdMs * exp(-1.5 * spread)) else it }
                HrvTrend.status(dropped, 89)?.let { people++; if (it.level == Level.LOW) caught++ }
            }
            println("hrv spread $spread, ${(share * 7).roundToLong()} mornings: falsely low ${100 * low / n}%, drop caught ${100 * caught / people}%")
            assertTrue("falsely low ${100 * low / n}%", low < n * 0.10)
            assertTrue("caught ${100 * caught / people}%", caught > people * 0.80)
        }
    }

    @Test fun pulseReadingSuitsSlowAndFastHeartsAndLowAndHighHrv() {
        for (bpm in listOf(42, 55, 70, 90)) for (rmssd in listOf(15.0, 30.0, 60.0, 110.0)) {
            if (bpm >= 90 && rmssd > 60) continue // not seen at rest
            val errors = (1..40).mapNotNull { seed ->
                val (t, v, truth) = FakePulse.resting(rmssd, 0, seed, beat = 60.0 / bpm)
                Ppg.analyze(t, v)?.takeIf { it.artifactPct <= HrvTrend.MAX_UNCLEAR }?.let {
                    assertTrue("$bpm bpm read as ${it.heartRate}", abs(it.heartRate - bpm) < 4)
                    it.rmssdMs / truth - 1
                }
            }.sorted()
            val typical = errors[errors.size / 2]
            println("pulse $bpm bpm, $rmssd ms: usable ${errors.size}/40, typical error %.0f%%, worst %.0f%%".format(typical * 100, errors.maxOf { abs(it) } * 100))
            assertTrue("$bpm bpm, $rmssd ms: only ${errors.size} usable", errors.size >= 36)
            // Very low HRV reads a little high: 30 pictures a second can't time a beat much closer than 5 ms.
            assertTrue("$bpm bpm, $rmssd ms: $typical", abs(typical) < if (rmssd < 20) 0.20 else 0.06)
        }
    }

    @Test fun sleepSurvivesOtherPhones() {
        // A night in minutes: 20 settling, then still with a turn now and then, a restless half hour, up at the end.
        fun night(r: Random, scale: Float, noise: Float) = List(480) { m ->
            val moving = m < 20 || m in 240 until 270 || m >= 470 || r.nextInt(25) == 0
            // The tracker adds up 300 samples a minute above a small gate, as this does.
            var hum = 0f
            repeat(300) { val x = sqrt(List(3) { r.nextGaussian() * noise }.sumOf { it * it }).toFloat(); if (x > 0.03f) hum += x }
            hum + if (moving) scale * (5 + 60 * r.nextFloat() * r.nextFloat()) else 0f
        }
        for (scale in listOf(1f, 4f, 20f)) for (noise in listOf(0f, 0.008f, 0.015f, 0.02f)) for (seed in 1L..8L) {
            val awake = SleepAnalysis.summarise(night(Random(seed), scale, noise), emptyList()).awake
            assertTrue("movement x$scale, noise $noise: $awake min awake, not about 60", awake in 42..72)
        }
    }

    /** A lift over a six-week block: how often a flat one is called up, and a real gain is seen. */
    @Test fun aLiftIsOnlySaidToHaveMovedWhenItDid() {
        val r = Random(5)
        fun calledUp(gain: Double, sessions: Int): Double {
            val people = 1500
            return (1..people).count {
                val noise = 0.015 + r.nextDouble() * 0.025
                val days = (0L..41L).shuffled(r).take(sessions).sorted()
                val level = 40 + r.nextDouble() * 160
                LiftTrend.move(days.map { d -> d to level * (1 + gain * d / 41) * (1 + r.nextGaussian() * noise) })!!.verdict == LiftTrend.Verdict.UP
            } * 100.0 / people
        }
        assertTrue("flat, 6 sessions: ${calledUp(0.0, 6)}%", calledUp(0.0, 6) < 18)
        assertTrue("flat, 12 sessions: ${calledUp(0.0, 12)}%", calledUp(0.0, 12) < 12)
        assertTrue("+8%, 6 sessions: ${calledUp(0.08, 6)}%", calledUp(0.08, 6) > 58)
        assertTrue("+8%, 12 sessions: ${calledUp(0.08, 12)}%", calledUp(0.08, 12) > 75)
        assertTrue("falling 8% is never called up", calledUp(-0.08, 6) < 2)
    }

    /** Bodyweight lifts, where the plan can turn from near the limit to easy sets and back with no change in strength. */
    @Test fun easierBodyweightSetsArentALossOfStrength() {
        fun called(gain: Double, sessions: Int, effortChanges: Boolean): Map<LiftTrend.Verdict, Int> {
            val r = Random(9)
            return (1..1500).map {
                val ability = 5 + r.nextDouble() * 11
                val left = 1 + r.nextInt(3)
                val later = if (effortChanges) (if (left >= 2) 0 else 4) else left
                val turn = 1 + r.nextInt(sessions - 2)
                val sets = (0 until sessions).map { i ->
                    val can = ability * (1 + gain * i / (sessions - 1)) * (1 + r.nextGaussian() * 0.065)
                    val reps = (can - if (i < turn) left else later).roundToInt().coerceAtLeast(1)
                    val rpe = ((10 - (can - reps).coerceAtLeast(0.0) + r.nextGaussian() * 0.8) * 2).roundToInt() / 2.0
                    SetWithTime(WorkoutSet(workoutId = i + 1L, exerciseId = 1, exerciseOrder = 0, setIndex = 0, reps = reps, rpe = rpe.coerceIn(5.0, 10.0), completed = true), i * 4L, "")
                }
                LiftTrend.block(ExerciseType.BODYWEIGHT, sets, -1, 80.0) { it }.move!!.verdict
            }.groupingBy { it }.eachCount().mapValues { it.value * 100 / 1500 }
        }
        fun Map<LiftTrend.Verdict, Int>.moved() = (this[LiftTrend.Verdict.UP] ?: 0) + (this[LiftTrend.Verdict.DOWN] ?: 0)
        assertTrue("flat, same effort: ${called(0.0, 6, false)}", called(0.0, 6, false).moved() < 12)
        assertTrue("flat, effort changes: ${called(0.0, 6, true)}", called(0.0, 6, true).moved() < 32)
        assertTrue("+25%, same effort: ${called(0.25, 12, false)}", (called(0.25, 12, false)[LiftTrend.Verdict.UP] ?: 0) > 65)
        assertTrue("+25% is hardly ever called down: ${called(0.25, 6, true)}", (called(0.25, 6, true)[LiftTrend.Verdict.DOWN] ?: 0) < 4)
    }
}
