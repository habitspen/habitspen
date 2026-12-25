package com.habitspen.feature.auth.parts

import com.habitspen.core.testing.MutableClock
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

/** A button's wait and how it is written (`core/cooldown.dart`). */
class CooldownTest {

    private val clock = MutableClock(date = LocalDate.of(2026, 12, 25), time = LocalTime.NOON)

    @Test
    fun `a wait is written as the phone writes it`() {
        assertEquals(expected = "60s", actual = formatCountdown(60))
        assertEquals(expected = "1m 01s", actual = formatCountdown(61))
        assertEquals(expected = "1h 02m 05s", actual = formatCountdown(3_725))
        assertEquals(expected = "1 second", actual = formatCountdownWords(1))
        assertEquals(expected = "45 seconds", actual = formatCountdownWords(45))
        assertEquals(expected = "1m 30s", actual = formatCountdownWords(90))
    }

    @Test
    fun `the server's own wait is replaced by what is left`() {
        val said = "Too many attempts. Try again in 1 minute."

        assertEquals(
            expected = "Too many attempts. Try again in 42 seconds.",
            actual = formatRateLimitMessage(said, 42),
        )
        assertEquals(expected = "You can try again now.", actual = formatRateLimitMessage(said, 0))
        assertEquals(
            expected = "Slow down. Try again in 5 seconds.",
            actual = formatRateLimitMessage("Slow down. Wait a moment and try again.", 5),
        )
        assertEquals(
            expected = "Come back on 3 January.",
            actual = formatRateLimitMessage("Come back on 3 January.", 30),
        )
    }

    @Test
    fun `the clock counts the wait while the app was away`() = runTest {
        val heard = mutableListOf<Int>()
        val cooldown = Cooldown(clock, this) { heard += it }

        cooldown.start(30)
        clock.advance(java.time.Duration.ofSeconds(25))
        cooldown.sync()

        assertEquals(expected = 5, actual = cooldown.secondsLeft)
        advanceTimeBy(30_000)
        runCurrent()
        assertEquals(expected = 0, actual = cooldown.secondsLeft)
        assertEquals(expected = 0, actual = heard.last())
        assertEquals(expected = 1, actual = heard.count { it == 0 })
    }

    @Test
    fun `a stopped wait says nothing more`() = runTest {
        val heard = mutableListOf<Int>()
        val cooldown = Cooldown(clock, this) { heard += it }

        cooldown.start(10)
        cooldown.stop()
        advanceTimeBy(20_000)
        runCurrent()

        assertEquals(expected = listOf(10), actual = heard)
    }
}
