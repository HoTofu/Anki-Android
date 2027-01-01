// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.evenglasses

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.Test

class GlassesScreenSyncTest {
    private class Command(
        val name: String,
        val content: Any?,
        val done: (Boolean) -> Unit,
    )

    private val sent = mutableListOf<Command>()
    private var now = 0L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var opened = 0

    private val screen =
        GlassesScreenSync(
            execute = { name, parameters, done -> sent.add(Command(name, parameters["content"], done)) },
            schedule = { delay, action -> timers.add(now + delay to action) },
        )

    private fun advance(millis: Long) {
        val end = now + millis
        while (true) {
            val next = timers.filter { it.first <= end }.minByOrNull { it.first } ?: break
            timers.remove(next)
            now = next.first
            next.second()
        }
        now = end
    }

    private fun succeed() = sent.last().done(true)

    private fun open() {
        screen.open(emptyMap()) { opened++ }
        succeed()
    }

    private val question = GlassesView("question", "Tap: show answer")

    @Test
    fun `the screen is only current once both parts have arrived`() {
        open()
        screen.show(question)
        assertThat(screen.isCurrent, equalTo(false))
        succeed()
        assertThat("the footer is still on its way", screen.isCurrent, equalTo(false))
        succeed()
        assertThat(screen.isCurrent, equalTo(true))
        screen.show(GlassesView("answer", "[Good]"))
        assertThat("gestures must wait for the answer", screen.isCurrent, equalTo(false))
    }

    @Test
    fun `an update which keeps failing is sent again`() {
        open()
        screen.show(question)
        repeat(GlassesScreenSync.MAX_ATTEMPTS + 1) {
            sent.last().done(false)
            advance(GlassesScreenSync.RETRY_DELAY_MS)
        }
        assertThat(screen.isCurrent, equalTo(false))
        val attempts = sent.size

        advance(GlassesScreenSync.RECOVERY_DELAY_MS)

        assertThat(sent, hasSize(attempts + 1))
        succeed()
        succeed()
        assertThat(screen.isCurrent, equalTo(true))
    }

    @Test
    fun `a command which is never answered is retried`() {
        open()
        screen.show(question)
        val attempts = sent.size

        advance(GlassesScreenSync.TIMEOUT_MS + GlassesScreenSync.RETRY_DELAY_MS)

        assertThat(sent, hasSize(attempts + 1))
    }

    @Test
    fun `nothing from before a disconnect is sent or applied afterwards`() {
        open()
        screen.show(question)
        val old = sent.last()
        old.done(false) // a retry is now pending
        screen.reset()
        sent.clear()

        old.done(true)
        advance(60_000)

        assertThat(sent, empty())
        assertThat(screen.isCurrent, equalTo(false))
    }

    @Test
    fun `the page is only created once`() {
        screen.open(emptyMap()) { opened++ }
        screen.open(emptyMap()) { opened++ }
        succeed()
        screen.open(emptyMap()) { opened++ }

        assertThat(sent.map { it.name }, contains("createPage"))
        assertThat(opened, equalTo(1))
    }
}
