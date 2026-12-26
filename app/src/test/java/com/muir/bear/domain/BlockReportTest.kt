package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BlockReportTest {
    private val start = LocalDate.of(2026, 11, 2) // a Monday
    private val end = start.plusDays(27)

    private fun squat(day: LocalDate, kg: Double, rpe: Double?) = BlockReport.Session(
        day, "Session 1 · Lower", 60, 8, "",
        listOf(
            BlockReport.DoneExercise(
                "Back Squat", TemplateImport.WEIGHT_REPS,
                listOf(
                    BlockReport.DoneSet("60 kg × 5", Strength.e1rm(60.0, 5), warmup = true, kind = "W"),
                    BlockReport.DoneSet("${Calc.fmt(kg)} kg × 5", Strength.e1rm(kg, 5), rpe),
                ),
                muscles = listOf("quadriceps"), secondary = listOf("glutes"),
            ),
        ),
    )

    private fun input(ask: Boolean = true) = BlockReport.Input(
        start = start,
        end = end,
        plans = listOf(BlockReport.Plan("Session 1 · Lower", "", listOf(BlockReport.PlanItem("Back Squat", 4, "5", 180)))),
        sessions = listOf(squat(start, 100.0, 7.0), squat(start.plusDays(21), 110.0, 8.5), squat(start.minusDays(3), 200.0, null)),
        other = listOf(BlockReport.Other(start.plusDays(2), "Conditioning · Bike", 20, 7)),
        sleepHours = listOf(start to 7.0, end to 8.0),
        bodyweight = listOf(start to 100.0, end to 98.0),
        niggles = listOf(BlockReport.Niggle(start.plusDays(5), "Left knee", 4, "stairs")),
        askForNextBlock = ask,
    )

    @Test fun collatesTheBlock() {
        val r = BlockReport.build(input())
        assertTrue(r, r.contains("Period: Mon 2 Nov 2026 – Sun 29 Nov 2026 (28 days, 4.0 weeks)"))
        assertTrue(r, r.contains("- Strength sessions: 2 (0.5 a week)"))
        // The program, with sets × target and rest.
        assertTrue(r, r.contains("- Back Squat — 4 × 5 · rest 3:00"))
        // Progress: first to last best set, warm-up marked and left out.
        assertTrue(r, r.contains("### Back Squat · 2 sessions"))
        assertTrue(r, r.contains("Best est. 1RM (kg): 116.67 → 128.33 (+10%)"))
        assertTrue(r, r.contains("- Mon 2 Nov: W 60 kg × 5, 100 kg × 5 @7"))
        assertTrue(r, r.contains("- Wed 4 Nov · Conditioning · Bike · 20 min · RPE 7"))
        assertTrue(r, r.contains("- Bodyweight: 100.0 → 98.0 kg"))
        assertTrue(r, r.contains("Left knee · 4/10 · stairs"))
        assertTrue(r, r.contains("quadriceps 0.5 · glutes 0.3"))
        assertTrue(r, r.contains("| Mon 2 Nov | 1 | 1 | 620 | 1 | 7.0 |"))
        // The session before the period stays out.
        assertFalse(r, r.contains("200 kg"))
        assertTrue(r, r.contains("\"format\": \"bear-program/1\""))
    }

    @Test fun importFormatIsOptionalAndParses() {
        assertFalse(BlockReport.build(input(ask = false)).contains("bear-program/1"))
        // The example handed to Claude must import cleanly.
        val parsed = TemplateImport.parse(BlockReport.IMPORT_EXAMPLE)
        assertTrue(parsed.problems.toString(), parsed.problems.isEmpty())
        assertTrue(parsed.templates.single().items.map { it.exercise } == listOf("Back Squat", "Copenhagen Plank", "Assault Bike"))
    }

    @Test fun highlightsPickTheGainAndTheStall() {
        fun bench(day: LocalDate, kg: Double) = BlockReport.Session(day, "Upper", 50, 7, "", listOf(
            BlockReport.DoneExercise("Bench Press", TemplateImport.WEIGHT_REPS, listOf(BlockReport.DoneSet("$kg × 5", Strength.e1rm(kg, 5)))),
        ))
        val h = BlockReport.highlights(input().copy(sessions = input().sessions + listOf(bench(start, 80.0), bench(start.plusDays(7), 80.0), bench(start.plusDays(14), 77.5))))
        assertEquals(5, h.sessions)
        assertEquals(1.25, h.sessionsPerWeek, 1e-9)
        assertEquals("Back Squat" to 10, h.bestGain)
        assertEquals("Bench Press" to 3, h.stalled)
        assertEquals(7.5, h.sleepHours!!, 1e-9)
    }

    @Test fun emptyPeriodStillReads() {
        val r = BlockReport.build(BlockReport.Input(start, end))
        assertTrue(r, r.contains("- Strength sessions: 0"))
        assertTrue(BlockReport.build(BlockReport.Input(start, start)).contains("(1 day, 0.1 weeks)"))
    }

    @Test fun mainLiftsAndPushedMusclesLeadTheReview() {
        val i = input().copy(
            sessions = listOf(100.0, 102.0, 105.0, 107.0).mapIndexed { n, kg -> squat(start.plusDays(7L * n), kg, 8.0) },
            mainLifts = listOf("Back Squat", "Bench Press"), push = listOf("quadriceps"), pushTarget = 8,
        )
        val h = BlockReport.highlights(i)
        assertEquals(listOf("Back Squat", "Bench Press"), h.main.map { it.name })
        assertEquals(LiftTrend.Verdict.UP, h.main[0].verdict)
        assertEquals(7, h.main[0].pct)
        assertTrue("one never done is still listed", h.main[1].points.isEmpty() && h.main[1].pct == null)
        assertTrue("and none is listed twice", h.lifts.isEmpty())
        assertEquals(BlockReport.Pushed("quadriceps", 1.0, 8), h.pushed.single())
        val r = BlockReport.build(i)
        assertTrue(r, r.contains("- Back Squat: 4 sessions, 1.0 a week, +7% (moved up)"))
        assertTrue(r, r.contains("- Bench Press: not done"))
        assertTrue(r, r.contains("in more than one session") && r.contains("(I average 1.0 strength sessions a week)"))
        assertTrue(r, r.contains("Pushed this block, aiming for 8 a week: quadriceps (1.0)"))
    }

    @Test fun theNextBlockCanNameItsMainLiftsAndMuscles() {
        val p = TemplateImport.parse(BlockReport.IMPORT_EXAMPLE)
        assertEquals(listOf(true, false, false), p.templates.single().items.map { it.main })
        assertEquals(listOf("lats", "hamstrings"), p.push)
        assertEquals("abdominals", Muscles.named(" Abs "))
        assertEquals("middle back", Muscles.named("Upper back"))
        assertEquals(null, Muscles.named("wings"))
    }
}
