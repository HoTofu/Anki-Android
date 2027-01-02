// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import anki.collection.OpChanges
import anki.scheduler.CardAnswer.Rating
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.cardviewer.TypeAnswerModifiers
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
            // notifies open screens, which show the selected deck
            undoableOp { decks.setCurrent(deckId) }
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
            val chosen =
                when (rating) {
                    1 -> Rating.AGAIN
                    2 -> Rating.HARD
                    3 -> Rating.GOOD
                    else -> Rating.EASY
                }
            var answered = false
            // notifies open screens, so the phone UI doesn't show stale counts
            undoableOp {
                // checked in the same block as the answer, so the phone can't act in between
                val queueState = queueStateFor(card) ?: return@undoableOp OpChanges.getDefaultInstance()
                sched.answerCard(queueState, chosen).also {
                    answered = true
                    answerUndoStep = undoStatus().lastStep
                }
            }
            if (!answered) return@runBlocking null
            shownCard = null
            currentState()
        }

    override fun undo(): GlassesState =
        runBlocking {
            var undone = false
            undoableOp {
                // checked in the same block, so an action on the phone is never the one undone
                if (!canUndoAnswer()) return@undoableOp OpChanges.getDefaultInstance()
                undo().also { undone = true }
            }
            if (undone) {
                answerUndoStep = null
                shownCard = null
            }
            currentState()
        }

    private fun Collection.canUndoAnswer(): Boolean = answerUndoStep != null && undoStatus().lastStep == answerUndoStep

    /** The queue state with [card] on top, keeping [card]'s running timer, or null if it isn't on top. */
    private fun Collection.queueStateFor(card: Card): CurrentQueueState? {
        val state = sched.currentQueueState() ?: return null
        return if (state.topCard.isUnchangedFrom(card)) state.copy(topCard = card) else null
    }

    /** False if this is another card, or [card] has been reviewed or rescheduled since it was read. */
    private fun Card.isUnchangedFrom(card: Card): Boolean =
        id == card.id && reps == card.reps && mod == card.mod && queue == card.queue && due == card.due

    private fun Collection.readState(): GlassesState {
        val state = sched.currentQueueState()
        if (state == null) {
            shownCard = null
            return GlassesState(card = null, new = 0, learn = 0, review = 0, canUndo = canUndoAnswer())
        }
        if (shownCard?.let { state.topCard.isUnchangedFrom(it) } != true) {
            shownCard = state.topCard
            turn++
        }
        val rendered = shownCard!!.renderOutput(this, reload = true)
        return GlassesState(
            card =
                GlassesCard(
                    turn = turn,
                    question = CardText.fromHtml(rendered.questionText),
                    answer = CardText.answerOnly(fillTypeAnswer(shownCard!!, rendered.answerText)),
                    // the backend wraps numbers in invisible Unicode isolation marks
                    intervals = sched.describeNextStates(state.states).map { it.replace(ISOLATION_MARKS, "") },
                ),
            new = state.counts.new,
            learn = state.counts.lrn,
            review = state.counts.rev,
            canUndo = canUndoAnswer(),
        )
    }

    /**
     * `{{type:Field}}` renders as a marker, which the reviewer replaces with a comparison against
     * what was typed. Nothing can be typed on the glasses, so show the expected answer.
     */
    private fun Collection.fillTypeAnswer(
        card: Card,
        answerHtml: String,
    ): String =
        TYPE_ANSWER.replace(answerHtml) { match ->
            val type = TypeAnswerModifiers.parse(match.groupValues[1])
            if (card.noteType(this).fields.none { it.name == type.fieldName }) {
                match.value
            } else {
                val value = card.note(this).getItem(type.fieldName)
                if (type.cloze) extractClozeForTyping(value, card.ord + 1) else value
            }
        }

    private companion object {
        val TYPE_ANSWER = Regex("\\[\\[type:(.+?)]]")
        val ISOLATION_MARKS = Regex("[\u2066-\u2069]")
    }
}
