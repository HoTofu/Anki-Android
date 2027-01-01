// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class CardTextTest {
    @Test
    fun `markup is removed and line breaks are kept`() {
        val html = "<style>b {}</style><div>one <b>two</b></div>\n<ul><li>three</li></ul>x &lt;b&gt; &#65;"
        assertThat(CardText.fromHtml(html), equalTo("one two\n- three\nx <b> A"))
    }

    @Test
    fun `media is replaced with placeholders`() {
        assertThat(CardText.fromHtml("""a<img src="x.png">[anki:play:q:0]"""), equalTo("a [image] [audio]"))
    }

    @Test
    fun `answer excludes the question`() {
        assertThat(CardText.answerOnly("front<hr id=answer>back"), equalTo("back"))
        assertThat(CardText.answerOnly("the whole [cloze]"), equalTo("the whole [cloze]"))
    }

    @Test
    fun `hints stay hidden`() {
        // what Anki renders for {{hint:Clue}}
        val html =
            """Capital?<br><a class=hint href="#" onclick="this.style.display='none';return false;">Clue</a>""" +
                """<div id="hint1" class=hint style="display: none">Starts with <div>P</div></div>"""
        assertThat(CardText.fromHtml(html), equalTo("Capital?\n[hint]"))
    }

    @Test
    fun `ruby readings are kept apart from their words`() {
        val html = "<ruby><rb>漢字</rb><rp>(</rp><rt>かんじ</rt><rp>)</rp></ruby>です"
        assertThat(CardText.fromHtml(html), equalTo("漢字[かんじ]です"))
    }

    @Test
    fun `accented entities are decoded`() {
        assertThat(CardText.fromHtml("caf&eacute; &deg;"), equalTo("café °"))
    }

    @Test
    fun `a greater-than sign inside an attribute is not card text`() {
        assertThat(CardText.fromHtml("""<span title="a > b">word</span>"""), equalTo("word"))
    }
}
