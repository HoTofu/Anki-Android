// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

enum class GlassesInput { TAP, UP, DOWN }

data class GlassesView(
    val body: String,
    val footer: String,
)

/**
 * The review flow when AnkiDroid drives the glasses itself. Mirrors `even-g2/src/controller.ts`.
 *
 * Gestures: tap acts, swipes move (between pages of a question, or between choices).
 * Double tap, which exits, is handled by the caller. Not thread safe: call from one thread.
 */
class GlassesReviewController(
    private val backend: GlassesBackend,
    private val render: (GlassesView) -> Unit,
) {
    private enum class Choice(
        val label: String,
    ) {
        AGAIN("Again"),
        HARD("Hard"),
        GOOD("Good"),
        EASY("Easy"),
        MORE("More"),
        UNDO("Undo"),
        DECKS("Decks"),
    }

    private sealed interface Screen {
        class Decks(
            val decks: List<GlassesDeck>,
            var cursor: Int = 0,
        ) : Screen

        class Question(
            val state: GlassesState,
            val card: GlassesCard,
            var page: Int = 0,
        ) : Screen

        class Answer(
            val state: GlassesState,
            val card: GlassesCard,
            var page: Int = 0,
            var cursor: Int = Choice.GOOD.ordinal,
        ) : Screen

        class Done(
            val canUndo: Boolean,
        ) : Screen

        class Failed(
            val message: String,
        ) : Screen
    }

    private var screen: Screen = Screen.Done(canUndo = false)

    /** Whether [screen] has been set from the collection yet */
    private var started = false

    /** Shows the decks with cards due. Also used to recover from errors. */
    fun start() = run { showDecks() }

    /** Redraws after reconnecting, keeping the wearer's place unless the card has changed. */
    fun resume() =
        run {
            when (val current = screen) {
                is Screen.Question -> keepIfCurrent(current.card)
                is Screen.Answer -> keepIfCurrent(current.card)
                is Screen.Failed -> showDecks()
                is Screen.Decks -> Unit
                is Screen.Done -> if (!started) showDecks()
            }
        }

    private fun keepIfCurrent(card: GlassesCard) {
        val state = backend.currentState()
        if (state.card?.turn != card.turn) show(state)
    }

    fun input(input: GlassesInput) =
        run {
            when (val current = screen) {
                is Screen.Failed -> if (input == GlassesInput.TAP) showDecks()
                is Screen.Done ->
                    if (input == GlassesInput.TAP) {
                        showDecks()
                    } else if (input == GlassesInput.UP && current.canUndo) {
                        show(backend.undo())
                    }
                is Screen.Decks ->
                    if (input == GlassesInput.TAP) {
                        val deck = current.decks.getOrNull(current.cursor)
                        if (deck == null) showDecks() else show(backend.selectDeck(deck.id.toLong()))
                    } else {
                        current.cursor = move(current.cursor, input, current.decks.size)
                    }
                is Screen.Question -> {
                    val last = GlassesPages.paginate(current.card.question).lastIndex
                    if (input != GlassesInput.TAP) {
                        current.page = move(current.page, input, last + 1)
                    } else if (current.page < last) {
                        current.page++
                    } else {
                        screen = Screen.Answer(current.state, current.card)
                    }
                }
                is Screen.Answer -> {
                    val choices = choices(current)
                    if (input != GlassesInput.TAP) {
                        current.cursor = move(current.cursor, input, choices.size)
                    } else {
                        choose(current, choices[current.cursor])
                    }
                }
            }
        }

    private fun choose(
        current: Screen.Answer,
        choice: Choice,
    ) {
        when (choice) {
            Choice.MORE -> current.page = (current.page + 1) % GlassesPages.paginate(current.card.answer).size
            Choice.DECKS -> showDecks()
            Choice.UNDO -> show(backend.undo())
            // if the card changed on the phone, show what's current now
            else -> show(backend.answer(current.card.turn, choice.ordinal + 1) ?: backend.currentState())
        }
    }

    private fun choices(current: Screen.Answer): List<Choice> =
        Choice.entries.filter {
            when (it) {
                Choice.MORE -> GlassesPages.paginate(current.card.answer).size > 1
                Choice.UNDO -> current.state.canUndo
                else -> true
            }
        }

    private fun move(
        index: Int,
        input: GlassesInput,
        size: Int,
    ): Int = (index + if (input == GlassesInput.UP) -1 else 1).coerceIn(0, maxOf(size - 1, 0))

    private fun showDecks() {
        screen = Screen.Decks(backend.decks())
        started = true
    }

    private fun show(state: GlassesState) {
        screen = state.card?.let { Screen.Question(state, it) } ?: Screen.Done(state.canUndo)
    }

    private fun run(action: () -> Unit) {
        try {
            action()
        } catch (e: Exception) {
            screen = Screen.Failed("AnkiDroid: ${e.message ?: e.javaClass.simpleName}")
        }
        render(view())
    }

    private fun view(): GlassesView =
        when (val current = screen) {
            is Screen.Failed ->
                GlassesView(GlassesPages.wrap(current.message).take(GlassesPages.ROWS).joinToString("\n"), "Tap: retry")
            is Screen.Done ->
                GlassesView("Deck finished for now.", if (current.canUndo) "Tap: decks   Swipe up: undo" else "Tap: decks")
            is Screen.Decks -> decksView(current)
            is Screen.Question -> {
                val pages = GlassesPages.paginate(current.card.question)
                val action = if (current.page < pages.lastIndex) "more (${current.page + 1}/${pages.size})" else "show answer"
                val state = current.state
                GlassesView(pages[current.page], "Tap: $action\nNew ${state.new}  Lrn ${state.learn}  Rev ${state.review}")
            }
            is Screen.Answer -> answerView(current)
        }

    private fun decksView(current: Screen.Decks): GlassesView {
        if (current.decks.isEmpty()) return GlassesView("No cards due. Well done!", "Tap: refresh")
        val first = current.cursor / GlassesPages.ROWS * GlassesPages.ROWS
        val body =
            current.decks
                .drop(first)
                .take(GlassesPages.ROWS)
                .mapIndexed { i, deck ->
                    val marker = if (first + i == current.cursor) "> " else "   "
                    val name = GlassesPages.shorten(deck.name, 22)
                    "$marker$name  ${deck.new}/${deck.learn}/${deck.review}"
                }.joinToString("\n")
        return GlassesView(body, "Swipe: move   Tap: review\nCounts: new/learning/review")
    }

    private fun answerView(current: Screen.Answer): GlassesView {
        val pages = GlassesPages.paginate(current.card.answer)
        val choices = choices(current)
        val selected = choices[current.cursor]
        val row = choices.joinToString(" ") { if (it == selected) "[${it.label}]" else it.label }
        val hint =
            when (selected) {
                Choice.MORE -> "Page ${current.page + 1}/${pages.size}"
                Choice.UNDO, Choice.DECKS -> "Tap: ${selected.label.lowercase()}"
                else -> "Next review: ${current.card.intervals[selected.ordinal]}"
            }
        return GlassesView(pages[current.page], "$row\n$hint")
    }
}
