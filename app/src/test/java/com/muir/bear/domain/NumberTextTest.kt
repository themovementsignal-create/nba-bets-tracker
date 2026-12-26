package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberTextTest {
    private fun split(s: String) = NumberText.parts(s).also { p -> assertEquals("nothing lost", s, p.joinToString("") { it.text }) }
        .joinToString("|") { if (it.isNumber) "[${it.text}]" else it.text }

    @Test fun unitsAreSetApartFromTheirNumbers() {
        assertEquals("[2,946]| kg", split("2,946 kg"))
        assertEquals("[8]| h |[05]| min", split("8 h 05 min"))
        assertEquals("[118]|%", split("118%"))
        assertEquals("[3]| of |[4]", split("3 of 4"))
        assertEquals("[-1.5]| kg", split("-1.5 kg"))
        assertEquals("[+4]|%", split("+4%"))
    }

    @Test fun numbersThatBelongTogetherStayTogether() {
        for (s in listOf("0:37", "62.5", "12 / 16", "4/5", "145×5", "20  10  2.5", "6–8", "07:30")) assertEquals("[$s]", split(s))
    }

    @Test fun wordsAreLeftAlone() {
        for (s in listOf("Ready", "–", "", "Just the bar")) assertEquals(s, split(s))
        assertEquals("[7]|.", split("7."))
    }
}
