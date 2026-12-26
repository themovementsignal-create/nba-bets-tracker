package com.muir.bear.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrefsTest {
    @Test fun numbersFallBackToTheDefault() {
        assertEquals(160, Prefs.PROTEIN_MIN.parse(null))
        assertEquals(160, Prefs.PROTEIN_MIN.parse("abc"))
        assertEquals(170, Prefs.PROTEIN_MIN.parse(" 170 "))
        assertEquals(97.5, Prefs.BODYWEIGHT_TARGET.parse("97,5"), 1e-9)
        assertEquals("98", Prefs.BODYWEIGHT_TARGET.format(98.0))
        assertEquals("8", Prefs.SLEEP_NEED.defaultText)
    }

    @Test fun switchesKeepTheirOldMeaning() {
        // Snore, morning check-in and Fuel prompt: on unless "0". The alarm: off until you set it.
        assertFalse(Prefs.ALARM_ON.parse(null))
        assertTrue(Prefs.ALARM_ON.parse("1"))
        assertTrue(Prefs.SNORE_ON.parse(null))
        assertTrue(Prefs.FUEL_PROMPT_ON.parse("1"))
        assertEquals("0", Prefs.SNORE_ON.format(false))
    }

    @Test fun optionalValuesCanBeUnset() {
        assertNull(Prefs.PROGRAM_REVIEW_SNOOZE.parse(""))
        assertEquals(20500L, Prefs.PROGRAM_START.parse("20500"))
        assertEquals("", Prefs.PROGRAM_START.defaultText)
        assertEquals("06:30", Prefs.ALARM_TIME.parse(null))
    }
}
