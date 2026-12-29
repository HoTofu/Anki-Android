// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.sched.CurrentQueueState
import com.ichi2.anki.observability.undoableOp
import kotlinx.coroutines.runBlocking

/**
 * Reviews cards from the collection with the same scheduler calls as the on-screen reviewer.
 *
 * Methods block, and are called from the HTTP server's threads; [GlassesApi] serializes them.
 */
class CollectionGlassesBackend : GlassesBackend {
    /** The card last sent to the glasses; its timer started when it was first sent. */
    private var shownCard: Card? = null
    private var turn = 0L

    /** The undo step created by the last answer from the glasses. */
    private var answerUndoStep: Int? = null

    override fun decks(): List<GlassesDeck> =
        runBlocking {
            withCol {
                sched
                    .deckDueTree()
                    .filter { it.hasCardsReadyToStudy() }
                    .map { GlassesDeck(it.did.toString(), it.fullDeckName, it.newCount, it.lrnCount, it.revCount) }
            }
        }

    override fun selectDeck(deckId: Long): GlassesState =
        runBlocking {
            withCol { decks.select(deckId) }
            shownCard = null
            currentState()
        }

    override fun currentState(): GlassesState = runBlocking { withCol { readState() } }

    override fun answer(
        turn: Long,
        rating: Int,
    ): GlassesState? =
        runBlocking {
            val card = shownCard
            if (card == null || turn != this@CollectionGlassesBackend.turn) return@runBlocking null
            // the card may have been reviewed on the phone, or the deck changed, since it was sent
            val queueState = withCol { queueStateFor(card) } ?: return@runBlocking null
            val chosen =
                when (rating) {
                    1 -> Rating.AGAIN
                    2 -> Rating.HARD
                    3 -> Rating.GOOD
                    else -> Rating.EASY
                }
            // notifies open screens, so the phone UI doesn't show stale counts
            undoableOp { sched.answerCard(queueState, chosen) }
            shownCard = null
            withCol {
                answerUndoStep = undoStatus().lastStep
                readState()
            }
        }

    override fun undo(): GlassesState =
        runBlocking {
            if (withCol { canUndoAnswer() }) {
                undoableOp { undo() }
                answerUndoStep = null
                shownCard = null
            }
            currentState()
        }

    private fun Collection.canUndoAnswer(): Boolean = answerUndoStep != null && undoStatus().lastStep == answerUndoStep

    /** The queue state with [card] on top, keeping [card]'s running timer, or null if it isn't on top. */
    private fun Collection.queueStateFor(card: Card): CurrentQueueState? {
        val state = sched.currentQueueState() ?: return null
        return if (state.topCard.id == card.id) state.copy(topCard = card) else null
    }

    private fun Collection.readState(): GlassesState {
        val state = sched.currentQueueState()
        if (state == null) {
            shownCard = null
            return GlassesState(card = null, new = 0, learn = 0, review = 0, canUndo = canUndoAnswer())
        }
        if (shownCard?.id != state.topCard.id) {
            shownCard = state.topCard
            turn++
        }
        val rendered = shownCard!!.renderOutput(this, reload = true)
        return GlassesState(
            card =
                GlassesCard(
                    turn = turn,
                    question = CardText.fromHtml(rendered.questionText),
                    answer = CardText.answerOnly(rendered.answerText),
                    // the backend wraps numbers in invisible Unicode isolation marks
                    intervals = sched.describeNextStates(state.states).map { it.replace(ISOLATION_MARKS, "") },
                ),
            new = state.counts.new,
            learn = state.counts.lrn,
            review = state.counts.rev,
            canUndo = canUndoAnswer(),
        )
    }

    private companion object {
        val ISOLATION_MARKS = Regex("[\u2066-\u2069]")
    }
}
