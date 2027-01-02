// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.RobolectricTest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.setMain
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CollectionGlassesBackendTest : RobolectricTest() {
    private val backend = CollectionGlassesBackend()

    /**
     * The backend blocks its caller, which is a background thread in the app. Here the caller is the
     * main thread, so notifying the UI must not be posted back to it, or the test deadlocks.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun runUiNotificationsInline() {
        Dispatchers.setMain(Dispatchers.Unconfined) // reset by RobolectricTest.tearDown
    }

    @Test
    fun `due decks are listed`() {
        addBasicNote("front", "back")
        assertThat(backend.decks(), hasSize(1))
    }

    @Test
    fun `answering records a review, once`() {
        addBasicNote("front", "back")
        val card = backend.currentState().card!!
        assertThat(card.question, equalTo("front"))
        assertThat(card.answer, equalTo("back"))

        assertThat(backend.answer(card.turn, 4), notNullValue())
        assertThat("a repeated request is rejected", backend.answer(card.turn, 4), nullValue())
        assertThat(col.db.queryScalar("select count() from revlog"), equalTo(1))
    }

    @Test
    fun `an answer can be undone`() {
        addBasicNote("front", "back")
        backend.answer(backend.currentState().card!!.turn, 4)

        val state = backend.undo()

        assertThat(state.card!!.question, equalTo("front"))
        assertThat(col.db.queryScalar("select count() from revlog"), equalTo(0))
    }

    @Test
    fun `an answer is rejected if the card was reviewed on the phone and is still next`() {
        addBasicNote("front", "back")
        val shown = backend.currentState().card!!
        // the only card stays on top of the queue after 'Again'
        col.sched.answerCard(col.sched.card!!, Rating.AGAIN)

        assertThat(backend.answer(shown.turn, 3), nullValue())
        assertThat(col.db.queryScalar("select count() from revlog"), equalTo(1))
        assertThat("the card is sent again as a new turn", backend.currentState().card!!.turn, not(equalTo(shown.turn)))
    }

    @Test
    fun `type in the answer cards show the correct answer`() {
        addBasicWithTypingNote("capital of France", "Paris")

        val card = backend.currentState().card!!

        assertThat(card.question, equalTo("capital of France"))
        assertThat(card.answer, equalTo("Paris"))
    }
}
