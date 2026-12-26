package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusclesTest {
    private val db = listOf(
        Triple("Barbell Deadlift", listOf("lower back"), listOf("glutes", "hamstrings")),
        Triple("Dumbbell Bicep Curl", listOf("biceps"), listOf("forearms")),
        Triple("Pullups", listOf("lats"), listOf("biceps", "middle back")),
        Triple("Barbell Hip Thrust", listOf("glutes"), listOf("hamstrings")),
    )

    @Test fun seededNamesWin() {
        assertEquals(listOf("quadriceps", "glutes", "hamstrings"), Muscles.lookup("Trap Bar Deadlift", db)!!.primary)
        assertEquals(listOf("hamstrings"), Muscles.lookup("nordic curl", db)!!.primary)
    }

    @Test fun matchesTheDatabaseLoosely() {
        assertEquals(listOf("biceps"), Muscles.lookup("DB Bicep Curls", db)!!.primary)
        assertEquals(listOf("lats"), Muscles.lookup("Pull-ups", db)!!.primary)
    }

    private fun main(name: String) = Muscles.lookup(name, db)?.primary

    @Test fun readsTheMovementInTheName() {
        assertEquals(listOf("chest", "triceps"), main("Machine Horizontal Press"))
        assertEquals(listOf("middle back", "lats"), main("Split-Stance Single-Arm Cable Row"))
        assertEquals(listOf("middle back", "lats"), main("Feet-Elevated Inverted Row (Smith)"))
        assertEquals(listOf("shoulders", "triceps"), main("Half-Kneeling Landmine Press"))
        assertEquals(listOf("quadriceps", "glutes"), main("Landmine Belt Squat"))
        assertEquals(listOf("hamstrings"), main("Hamstring Curl"))
        assertEquals(listOf("lower back", "hamstrings"), main("Jefferson Curl"))
        assertEquals(listOf("quadriceps"), main("Reverse Nordics"))
        assertEquals(listOf("hamstrings"), main("Assisted Nordic"))
        assertEquals(listOf("calves"), main("Single-Leg Bent-Knee Calf Raise"))
        assertEquals(listOf("abdominals"), main("Hanging Knee Raise"))
        assertEquals(listOf("triceps"), main("Triceps Pushdown (Cable - Straight Bar)"))
        assertEquals(listOf("lats"), main("Straight Arm Pushdown"))
        assertEquals(listOf("hamstrings", "glutes"), main("Single Leg RDL"))
        assertEquals(listOf("forearms", "abdominals"), main("Suitcase Carry"))
    }

    @Test fun mobilityJumpsAndCardioArentHardSets() {
        for (n in listOf("90/90 Breathing", "Hip Airplane", "Adductor Rockbacks", "Lateral Hop", "Assault Bike Intervals", "Hamstring Stretch", "Ankle CARs")) {
            assertNull(n, main(n))
            assertTrue(n, Muscles.isNotStrength(n))
        }
        assertFalse(Muscles.isNotStrength("Machine Row"))
    }

    @Test fun earlierWrongGuessesArePutRightButNotYours() {
        val db = db + Triple("Single-Arm Cable Crossover", listOf("chest"), emptyList())
        // Three of five words in common: the old guess.
        assertEquals(listOf("middle back", "lats"), Muscles.corrected("Single Arm Cable Row", listOf("chest"), emptyList(), db)!!.primary)
        assertNull("chosen by hand", Muscles.corrected("Single Arm Cable Row", listOf("traps"), emptyList(), db))
        assertNull("already right", Muscles.corrected("Single Arm Cable Row", listOf("middle back", "lats"), listOf("biceps", "shoulders"), db))
        assertEquals(listOf("chest", "triceps"), Muscles.corrected("Floor Press", emptyList(), emptyList(), db)!!.primary)
    }

    @Test fun unknownStaysUnknown() {
        assertNull(Muscles.lookup("Turkish Get-Up", db))
        assertNull("chest or shoulders? Not ours to guess", Muscles.lookup("Single Arm Dumbbell Press", db))
        assertNull(Muscles.lookup("", db))
    }
}
