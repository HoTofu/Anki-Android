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
}
