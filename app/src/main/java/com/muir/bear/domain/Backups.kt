package com.muir.bear.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** The daily backup files: compressed, and only a few kept, so Android's 25 MB cloud backup never fills up. */
object Backups {
    const val KEEP_DAILY = 3
    const val DAILY = "auto-"
    const val BEFORE_RESTORE = "before-restore-"
    const val BEFORE_TIDY = "before-tidy-"

    fun compress(text: String): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray(Charsets.UTF_8)) } }.toByteArray()

    /** Reads a backup whether or not it's compressed (older ones and shared ones are plain JSON). */
    fun text(bytes: ByteArray): String {
        val zipped = bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
        return (if (zipped) GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() } else bytes).toString(Charsets.UTF_8)
    }

    /**
     * Which of [files] (name to last-changed time) can go: all but the newest [KEEP_DAILY] daily
     * copies and the newest safety copy from before a restore, and from before exercises were joined
     * or corrected. Anything else is left alone.
     */
    fun toDelete(files: List<Pair<String, Long>>): List<String> {
        fun old(prefix: String, keep: Int) = files.filter { it.first.startsWith(prefix) }.sortedByDescending { it.second }.drop(keep)
        return (old(DAILY, KEEP_DAILY) + old(BEFORE_RESTORE, 1) + old(BEFORE_TIDY, 1)).map { it.first }
    }
}
