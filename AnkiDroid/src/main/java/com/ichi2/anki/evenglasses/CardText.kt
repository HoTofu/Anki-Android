// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

/** Converts rendered card HTML into the plain text which the G2 display can show. */
object CardText {
    private val HIDDEN_STYLE = Regex("(display\\s*:\\s*none|visibility\\s*:\\s*hidden)", RegexOption.IGNORE_CASE)
    private val AUDIO = Regex("\\[anki:play:[qa]:\\d+]|\\[sound:[^\\[\\]]*]")
    private val TYPE_ANSWER = Regex("\\[\\[type:[^]]*]]")
    private val ANSWER_RULE = Regex("<hr\\b[^>]*\\bid\\s*=\\s*[\"']?answer\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val MATH_DELIMITER = Regex("\\\\[()\\[\\]]")
    private val SPACES = Regex("[ \\t\\x0B\\f\\r]+")
    private val BLOCKS = setOf("div", "p", "ul", "ol", "table", "tr", "blockquote", "h1", "h2", "h3", "h4", "h5", "h6")

    /** The part of the answer side below `<hr id=answer>`, or the whole side if there is none. */
    fun answerOnly(answerHtml: String): String {
        val rule = ANSWER_RULE.find(answerHtml) ?: return fromHtml(answerHtml)
        return fromHtml(answerHtml.substring(rule.range.last + 1)).ifEmpty { fromHtml(answerHtml) }
    }

    fun fromHtml(html: String): String {
        val body = Jsoup.parseBodyFragment(html).body()
        body.select("style, script, template").remove()
        // what the card hides, such as the content of {{hint:}} fields, must not be given away
        body.select("[style], [hidden]").filter { it.hasAttr("hidden") || HIDDEN_STYLE.containsMatchIn(it.attr("style")) }.forEach {
            it.remove()
        }
        // the link which reveals a hint can't be followed on the glasses
        body.select("a.hint").forEach { it.text("[hint]") }
        body.select("rp").remove()
        body.select("rt").forEach { if (it.text().isNotBlank()) it.text("[${it.text().trim()}]") }
        body.select("svg, img").forEach { it.replaceWith(TextNode(" [image] ")) }

        var text = plainText(body)
        text = AUDIO.replace(text, " [audio] ")
        text = TYPE_ANSWER.replace(text, "")
        text = MATH_DELIMITER.replace(text, "")
        return text
            .replace('\u00A0', ' ')
            .split('\n')
            .map { SPACES.replace(it, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
    }

    private fun plainText(root: Element): String {
        val text = StringBuilder()
        NodeTraversor.traverse(
            object : NodeVisitor {
                override fun head(
                    node: Node,
                    depth: Int,
                ) {
                    if (node is TextNode) {
                        // newlines in HTML source are just whitespace
                        text.append(node.wholeText.replace('\n', ' '))
                    } else if (node is Element) {
                        when (node.normalName()) {
                            "br", "hr" -> text.append('\n')
                            "li" -> text.append("\n- ")
                            in BLOCKS -> text.append('\n')
                        }
                    }
                }

                override fun tail(
                    node: Node,
                    depth: Int,
                ) {
                    if (node !is Element) return
                    when (node.normalName()) {
                        "td", "th" -> text.append(' ')
                        "li", in BLOCKS -> text.append('\n')
                    }
                }
            },
            root,
        )
        return text.toString()
    }
}
