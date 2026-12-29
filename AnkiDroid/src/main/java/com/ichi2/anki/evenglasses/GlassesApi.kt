// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

/** A deck which has cards due today. [id] is a string: JavaScript can't hold every 64-bit integer. */
data class GlassesDeck(
    val id: String,
    val name: String,
    val new: Int,
    val learn: Int,
    val review: Int,
)

/** What the glasses should show next. [card] is null when the selected deck is finished. */
data class GlassesState(
    val card: GlassesCard?,
    val new: Int,
    val learn: Int,
    val review: Int,
    val canUndo: Boolean,
)

/**
 * @property turn identifies one showing of a card. An answer must quote it, so a repeated or late
 * request can't answer a card twice.
 * @property intervals the next review times for Again, Hard, Good and Easy
 */
data class GlassesCard(
    val turn: Long,
    val question: String,
    val answer: String,
    val intervals: List<String>,
)

interface GlassesBackend {
    fun decks(): List<GlassesDeck>

    fun selectDeck(deckId: Long): GlassesState

    fun currentState(): GlassesState

    /** @return null if [turn] is no longer the card on top of the queue */
    fun answer(
        turn: Long,
        rating: Int,
    ): GlassesState?

    /** Undoes the last answer given from the glasses, if nothing else has happened since. */
    fun undo(): GlassesState
}

/**
 * Routes requests from the G2 plugin. Every request other than a CORS preflight must carry the
 * pairing code, as any app or web page on the phone is able to reach the loopback address.
 */
class GlassesApi(
    private val backend: GlassesBackend,
    private val pairingCode: String,
) {
    fun handle(request: HttpRequest): HttpResponse {
        if (request.method == "OPTIONS") return HttpResponse(204)
        if (!isAuthorized(request)) return error(401, "Wrong pairing code")
        // one request at a time: the backend remembers which card is being shown
        return synchronized(this) { route(request) }
    }

    private fun route(request: HttpRequest): HttpResponse =
        when (request.method to request.path) {
            "GET" to "/v1/decks" -> ok(mapOf("decks" to backend.decks().map { it.toMap() }))
            "GET" to "/v1/card" -> ok(backend.currentState().toMap())
            "POST" to "/v1/select" -> {
                val deckId = request.form["deckId"]?.toLongOrNull()
                if (deckId == null) error(400, "deckId is required") else ok(backend.selectDeck(deckId).toMap())
            }
            "POST" to "/v1/answer" -> answer(request)
            "POST" to "/v1/undo" -> ok(backend.undo().toMap())
            else -> error(404, "Not found")
        }

    private fun answer(request: HttpRequest): HttpResponse {
        val turn = request.form["turn"]?.toLongOrNull()
        val rating = request.form["rating"]?.toIntOrNull()
        if (turn == null || rating == null || rating !in 1..4) return error(400, "turn and rating (1-4) are required")
        val next = backend.answer(turn, rating) ?: return error(409, "That card is no longer current")
        return ok(next.toMap())
    }

    private fun isAuthorized(request: HttpRequest): Boolean {
        val given = request.headers["authorization"]?.removePrefix("Bearer ") ?: return false
        return java.security.MessageDigest.isEqual(given.toByteArray(), pairingCode.toByteArray())
    }

    private fun ok(body: Map<String, Any?>) = HttpResponse(200, toJson(body))

    private fun error(
        status: Int,
        message: String,
    ) = HttpResponse(status, toJson(mapOf("error" to message)))

    private fun GlassesDeck.toMap() = mapOf("id" to id, "name" to name, "new" to new, "learn" to learn, "review" to review)

    private fun GlassesState.toMap() =
        mapOf(
            "card" to
                card?.let {
                    mapOf("turn" to it.turn, "question" to it.question, "answer" to it.answer, "intervals" to it.intervals)
                },
            "new" to new,
            "learn" to learn,
            "review" to review,
            "canUndo" to canUndo,
        )
}

/** A minimal JSON writer, so this file stays testable without Android's `org.json`. */
internal fun toJson(value: Any?): String =
    when (value) {
        null -> "null"
        is Number, is Boolean -> value.toString()
        is Map<*, *> -> value.entries.joinToString(",", "{", "}") { "${toJson(it.key.toString())}:${toJson(it.value)}" }
        is Iterable<*> -> value.joinToString(",", "[", "]") { toJson(it) }
        else ->
            buildString {
                append('"')
                for (c in value.toString()) {
                    when {
                        c == '"' -> append("\\\"")
                        c == '\\' -> append("\\\\")
                        c == '\n' -> append("\\n")
                        c < ' ' -> append("\\u").append(c.code.toString(16).padStart(4, '0'))
                        else -> append(c)
                    }
                }
                append('"')
            }
    }
