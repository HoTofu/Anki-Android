// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

/**
 * Splits card text into screen-sized pages. The G2 font is proportional, so the limits are
 * deliberately conservative estimates for the 576px wide display.
 */
object GlassesPages {
    const val COLUMNS = 40
    const val ROWS = 7

    /** East Asian wide characters take about two columns */
    private val WIDE =
        Regex("[\\u1100-\\u115f\\u2e80-\\ua4cf\\uac00-\\ud7a3\\uf900-\\ufaff\\ufe30-\\ufe4f\\uff00-\\uff60\\uffe0-\\uffe6]")

    fun width(text: String): Int = text.length + WIDE.findAll(text).count()

    /** The end of [name], which distinguishes subdecks, if all of it takes more than [columns]. */
    fun shorten(
        name: String,
        columns: Int,
    ): String {
        if (width(name) <= columns) return name
        var start = name.length
        while (start > 0) {
            val previous = start - Character.charCount(name.codePointBefore(start))
            if (width(name.substring(previous)) > columns - 1) break
            start = previous
        }
        return "…${name.substring(start)}"
    }

    fun paginate(text: String): List<String> = wrap(text).chunked(ROWS) { it.joinToString("\n") }

    fun wrap(text: String): List<String> {
        val lines = mutableListOf<String>()
        for (paragraph in text.split('\n')) {
            var line = ""
            for (word in paragraph.split(' ').filter { it.isNotEmpty() }) {
                val joined = if (line.isEmpty()) word else "$line $word"
                if (width(joined) <= COLUMNS) {
                    line = joined
                    continue
                }
                if (line.isNotEmpty()) lines.add(line)
                line = ""
                // a word longer than a line, or text written without spaces
                var index = 0
                while (index < word.length) {
                    val next = String(Character.toChars(word.codePointAt(index)))
                    if (width(line + next) > COLUMNS) {
                        lines.add(line)
                        line = ""
                    }
                    line += next
                    index += next.length
                }
            }
            lines.add(line)
        }
        return lines
    }
}
