package com.muir.bear.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupsTest {
    @Test fun compressedAndPlainBothRead() {
        val json = """{"app":"training","note":"ä ✓ 100 kg"}""".repeat(500)
        val small = Backups.compress(json)
        assertTrue(small.size * 5 < json.length)
        assertEquals(json, Backups.text(small))
        assertEquals("backups from before compression", json, Backups.text(json.toByteArray()))
        assertEquals("", Backups.text(ByteArray(0)))
    }

    @Test fun keepsTheNewestThreeAndTheLastSafetyCopy() {
        val files = (1L..10L).map { "auto-2026-12-%02d.json".format(it) to it } +
            listOf("auto-2026-12-11.json.gz" to 11L, "before-restore-1.json" to 2L, "before-restore-2.json.gz" to 3L, "something-else.json" to 0L)
        val gone = Backups.toDelete(files)
        assertEquals((1L..8L).map { "auto-2026-12-%02d.json".format(it) }.toSet() + "before-restore-1.json", gone.toSet())
        assertEquals(emptyList<String>(), Backups.toDelete(files.filter { it.first !in gone }))
        assertEquals("and one from before exercises were joined", listOf("before-tidy-1.json.gz"), Backups.toDelete(listOf("before-tidy-1.json.gz" to 1L, "before-tidy-2.json.gz" to 2L, "before-restore-3.json.gz" to 3L)))
    }
}
