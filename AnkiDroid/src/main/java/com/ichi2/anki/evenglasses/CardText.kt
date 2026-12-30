// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

/** Converts rendered card HTML into the plain text which the G2 display can show. */
object CardText {
    private val INVISIBLE =
        Regex("<(style|script)\\b[^>]*>.*?</\\1\\s*>|<!--.*?-->", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val SVG = Regex("<svg\\b.*?</svg\\s*>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val IMAGE = Regex("<img\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val AUDIO = Regex("\\[anki:play:[qa]:\\d+]|\\[sound:[^\\[\\]]*]")
    private val TYPE_ANSWER = Regex("\\[\\[type:[^]]*]]")
    private val ANSWER_RULE = Regex("<hr\\b[^>]*\\bid\\s*=\\s*[\"']?answer\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val LINE_BREAK =
        Regex(
            "<br\\b[^>]*>|<hr\\b[^>]*>|</(div|p|li|tr|h[1-6])\\s*>|<(div|p|ul|ol|table)\\b[^>]*>",
            RegexOption.IGNORE_CASE,
        )
    private val LIST_ITEM = Regex("<li\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val TABLE_CELL = Regex("</t[dh]\\s*>", RegexOption.IGNORE_CASE)
    private val TAG = Regex("</?[a-zA-Z][^>]*>")
    private val MATH_DELIMITER = Regex("\\\\[()\\[\\]]")
    private val ENTITY = Regex("&(#[xX]?[0-9a-fA-F]+|[a-zA-Z]+);")
    private val SPACES = Regex("[ \\t\\x0B\\f\\r]+")

    private val NAMED_ENTITIES =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to " ",
            "ndash" to "–",
            "mdash" to "—",
            "hellip" to "…",
            "times" to "×",
            "rarr" to "→",
            "larr" to "←",
        )

    /** The part of the answer side below `<hr id=answer>`, or the whole side if there is none. */
    fun answerOnly(answerHtml: String): String {
        val rule = ANSWER_RULE.find(answerHtml) ?: return fromHtml(answerHtml)
        return fromHtml(answerHtml.substring(rule.range.last + 1)).ifEmpty { fromHtml(answerHtml) }
    }

    fun fromHtml(html: String): String {
        var text = INVISIBLE.replace(html, "")
        // newlines in HTML source are just whitespace
        text = text.replace('\n', ' ')
        text = SVG.replace(text, " [image] ")
        text = IMAGE.replace(text, " [image] ")
        text = AUDIO.replace(text, " [audio] ")
        text = TYPE_ANSWER.replace(text, "")
        text = LIST_ITEM.replace(text, "\n- ")
        text = LINE_BREAK.replace(text, "\n")
        text = TABLE_CELL.replace(text, " ")
        text = TAG.replace(text, "")
        text = MATH_DELIMITER.replace(text, "")
        // decode last, so an escaped "&lt;b&gt;" is shown rather than removed
        text = ENTITY.replace(text) { decode(it) }
        return text
            .replace('\u00A0', ' ')
            .split('\n')
            .map { SPACES.replace(it, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun decode(match: MatchResult): String {
        val name = match.groupValues[1]
        if (!name.startsWith("#")) return NAMED_ENTITIES[name] ?: match.value
        val hex = name.length > 1 && (name[1] == 'x' || name[1] == 'X')
        val codePoint = name.substring(if (hex) 2 else 1).toIntOrNull(if (hex) 16 else 10)
        if (codePoint == null || !Character.isValidCodePoint(codePoint)) return match.value
        return String(Character.toChars(codePoint))
    }
}
