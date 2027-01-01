// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

/**
 * Keeps the two text containers of the glasses page up to date, one command at a time.
 * Not thread safe: call from one thread, including the [execute] and [schedule] callbacks.
 *
 * @param execute runs a page command, reporting whether it succeeded
 * @param schedule runs an action after a delay in milliseconds
 */
class GlassesScreenSync(
    private val execute: (name: String, parameters: Map<String, Any>, done: (Boolean) -> Unit) -> Unit,
    private val schedule: (delayMs: Long, action: () -> Unit) -> Unit,
) {
    private enum class Part(
        val containerId: Int,
        val containerName: String,
    ) {
        BODY(1, "body"),
        FOOTER(2, "footer"),
    }

    /** Changes on [reset], so that nothing from an earlier connection is sent or applied */
    private var generation = 0
    private var opening = false
    private var isOpen = false
    private var sending = false
    private var wanted: GlassesView? = null

    /** What has been confirmed to be on screen, or null if unknown */
    private var shownBody: String? = null
    private var shownFooter: String? = null

    /** Whether the wearer can see the latest view. Gestures made before then must be ignored. */
    val isCurrent: Boolean
        get() = isOpen && !sending && wanted?.let { it.body == shownBody && it.footer == shownFooter } == true

    /** Creates the page, unless that has been done already. */
    fun open(
        page: Map<String, Any>,
        onOpen: () -> Unit,
    ) {
        if (isOpen || opening) return
        opening = true
        command("createPage", page) { success ->
            opening = false
            if (success) {
                isOpen = true
                onOpen()
                sendNext()
            } else {
                schedule(RECOVERY_DELAY_MS, guarded { open(page, onOpen) })
            }
        }
    }

    fun show(view: GlassesView) {
        wanted = view
        sendNext()
    }

    /** The connection was lost: forget the page and everything waiting to be sent to it. */
    fun reset() {
        generation++
        opening = false
        isOpen = false
        sending = false
        wanted = null
        shownBody = null
        shownFooter = null
    }

    /** Runs a page command, retrying while the SDK is busy, for instance with its own heartbeat. */
    fun command(
        name: String,
        parameters: Map<String, Any>,
        attempt: Int = 0,
        done: (Boolean) -> Unit = {},
    ) {
        var settled = false
        val finish = { success: Boolean ->
            if (!settled) {
                settled = true
                if (success || attempt >= MAX_ATTEMPTS) {
                    done(success)
                } else {
                    schedule(RETRY_DELAY_MS, guarded { command(name, parameters, attempt + 1, done) })
                }
            }
        }
        val sentIn = generation
        schedule(TIMEOUT_MS, guarded { finish(false) })
        try {
            execute(name, parameters) { success -> if (sentIn == generation) finish(success) }
        } catch (e: Exception) {
            finish(false)
        }
    }

    /** [action], skipped if the connection has been reset by the time it runs */
    private fun guarded(action: () -> Unit): () -> Unit {
        val createdIn = generation
        return { if (createdIn == generation) action() }
    }

    private fun sendNext() {
        val view = wanted ?: return
        if (!isOpen || sending) return
        val part =
            when {
                view.body != shownBody -> Part.BODY
                view.footer != shownFooter -> Part.FOOTER
                else -> return
            }
        val content = if (part == Part.BODY) view.body else view.footer
        sending = true
        val parameters =
            mapOf(
                "containerId" to part.containerId,
                "containerName" to part.containerName,
                // empty content leaves the old text on screen
                "content" to content.ifEmpty { " " },
            )
        command("updateText", parameters) { success ->
            sending = false
            if (success) {
                if (part == Part.BODY) shownBody = content else shownFooter = content
                sendNext()
            } else {
                // unknown what is on screen now: send everything again later
                shownBody = null
                shownFooter = null
                schedule(RECOVERY_DELAY_MS, guarded { sendNext() })
            }
        }
    }

    companion object {
        const val RETRY_DELAY_MS = 250L
        const val RECOVERY_DELAY_MS = 2_000L
        const val TIMEOUT_MS = 5_000L
        const val MAX_ATTEMPTS = 12
    }
}
