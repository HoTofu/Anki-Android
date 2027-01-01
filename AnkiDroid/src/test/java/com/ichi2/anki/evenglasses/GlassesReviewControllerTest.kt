// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class GlassesReviewControllerTest {
    private val answers = mutableListOf<Pair<Long, Int>>()
    private var turn = 1L
    private var stale = false

    private fun state() = GlassesState(GlassesCard(turn, "question $turn", "answer $turn", listOf("1m", "6m", "10m", "4d")), 1, 0, 2, false)

    private val backend =
        object : GlassesBackend {
            override fun decks() = listOf(GlassesDeck("1", "Default", 1, 0, 2))

            override fun selectDeck(deckId: Long) = state()

            override fun currentState() = state()

            override fun answer(
                turn: Long,
                rating: Int,
            ): GlassesState? {
                if (stale) return null
                answers.add(turn to rating)
                this@GlassesReviewControllerTest.turn++
                return state()
            }

            override fun undo() = state()
        }

    private var view = GlassesView("", "")
    private val controller = GlassesReviewController(backend) { view = it }

    private fun toAnswer() {
        controller.start()
        controller.input(GlassesInput.TAP) // pick the deck
        controller.input(GlassesInput.TAP) // show the answer
    }

    @Test
    fun `two taps answer Good`() {
        toAnswer()
        assertThat(view.footer, containsString("[Good]"))
        assertThat(view.footer, containsString("10m"))
        controller.input(GlassesInput.TAP)
        assertThat(answers, equalTo(listOf(1L to 3)))
        assertThat(view.body, equalTo("question 2"))
    }

    @Test
    fun `swiping moves between ratings`() {
        toAnswer()
        repeat(3) { controller.input(GlassesInput.UP) }
        controller.input(GlassesInput.TAP)
        assertThat(answers, equalTo(listOf(1L to 1)))
    }

    @Test
    fun `a stale card is replaced by the current one`() {
        toAnswer()
        stale = true
        turn = 9
        controller.input(GlassesInput.TAP)
        assertThat(view.body, equalTo("question 9"))
    }

    @Test
    fun `pages fit the screen, including text without spaces`() {
        val pages = GlassesPages.paginate("word ".repeat(200) + "\n" + "漢".repeat(100))
        for (page in pages) {
            assertThat(page.lines().size <= GlassesPages.ROWS, equalTo(true))
            assertThat(page.lines().all { GlassesPages.width(it) <= GlassesPages.COLUMNS }, equalTo(true))
        }
    }

    @Test
    fun `reconnecting keeps the place in the review`() {
        toAnswer()
        val before = view

        controller.resume()

        assertThat(view, equalTo(before))
    }

    @Test
    fun `reconnecting shows the new card if it changed meanwhile`() {
        toAnswer()
        turn = 5

        controller.resume()

        assertThat(view.body, equalTo("question 5"))
    }

    @Test
    fun `long deck names are cut to fit, without splitting characters`() {
        for (name in listOf("漢".repeat(40), "😀".repeat(40), "x" + "😀".repeat(40))) {
            val short = GlassesPages.shorten(name, 22)
            assertThat(GlassesPages.width(short) <= 22, equalTo(true))
            assertThat(short.indices.none { short[it].isLowSurrogate() && !short[it - 1].isHighSurrogate() }, equalTo(true))
        }
    }
}
