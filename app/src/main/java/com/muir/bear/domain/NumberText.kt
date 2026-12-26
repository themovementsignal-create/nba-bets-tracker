package com.muir.bear.domain

/** Splits text shown large into its numbers and the words around them, so each can have its own type. */
object NumberText {
    // "2,946", "62.5", "-3", "8:05", and numbers belonging together: "12 / 16", "100 × 5", "20  10  2.5".
    private val number = Regex("[+−-]?\\d[\\d.,:]*(?:[\\s/×–]+\\d[\\d.,:]*)*(?<![.,:])")

    data class Part(val text: String, val isNumber: Boolean)

    /** The text in order, nothing lost: "8 h 05 min" is 8, " h ", 05, " min". */
    fun parts(text: String): List<Part> {
        val out = mutableListOf<Part>()
        var at = 0
        for (m in number.findAll(text)) {
            if (m.range.first > at) out += Part(text.substring(at, m.range.first), false)
            out += Part(m.value, true)
            at = m.range.last + 1
        }
        if (at < text.length) out += Part(text.substring(at), false)
        return out
    }
}
