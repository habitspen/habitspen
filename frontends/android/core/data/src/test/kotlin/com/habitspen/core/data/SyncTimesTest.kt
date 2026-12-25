package com.habitspen.core.data

import com.habitspen.core.testing.FakeAnswer
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SYNC = "POST /sync"

/** When a round runs (SY-02, SY-05), in virtual time. */
public class SyncTimesTest {

    private val SyncWorld.rounds: Int
        get() = server.asked.count { it == SYNC }

    @Test
    public fun `a change goes up 800 ms after the last one`(): Unit = syncTest {
        val phone = signedInPhone()
        val before = rounds

        phone.addHabit("Read")
        moment(500.milliseconds)
        phone.addHabit("Swim")
        moment(799.milliseconds)
        assertEquals(expected = before, actual = rounds)
        moment(1.milliseconds)

        assertEquals(expected = before + 1, actual = rounds)
        moment()
        assertEquals(expected = 2, actual = account.habits.size)
        assertEquals(expected = before + 1, actual = rounds)
    }

    @Test
    public fun `every minute while the app is open, and at once on coming back`(): Unit = syncTest {
        val phone = signedInPhone()
        moment(1.minutes)
        val before = rounds

        moment(1.minutes)
        assertEquals(expected = before + 1, actual = rounds)
        phone.store.sync.appLeft()
        moment(10.minutes)
        assertEquals(expected = before + 1, actual = rounds)

        phone.store.sync.appOpened()
        moment(1.milliseconds)
        assertEquals(expected = before + 2, actual = rounds)
        moment(1.minutes)
        assertEquals(expected = before + 3, actual = rounds)
    }

    @Test
    public fun `a process that Android woke for a reminder doesn't sync`(): Unit = syncTest {
        val phone = signedInPhone()
        val before = server.requests.size

        phone.restart(isOpened = false)
        moment(5.minutes)
        assertEquals(expected = before, actual = server.requests.size)

        phone.store.sync.appOpened()
        moment()
        assertTrue(server.requests.size > before)
    }

    @Test
    public fun `a change during a round goes up in one more`(): Unit = syncTest {
        val phone = signedInPhone()
        server.latency = 3.seconds
        phone.addHabit("Read")
        moment(1.seconds)
        assertTrue(phone.status.running)
        phone.addHabit("Swim")
        val during = rounds

        moment(10.seconds)

        assertEquals(expected = listOf("Read", "Swim"), actual = account.habits.map { it.name }.sorted())
        assertTrue(rounds > during)
        moment(5.seconds)
        assertEquals(expected = 0, actual = phone.waiting())
        assertFalse(phone.status.running)
    }

    @Test
    public fun `after a 429 nothing goes out before the time is over, and then it goes on by itself`(): Unit =
        syncTest {
            val phone = signedInPhone()
            server.answerInstead = { FakeAnswer(status = 429, body = """{"detail":"Slow down."}""", retryAfter = 40) }
            assertFalse(phone.store.sync.syncNow())
            assertEquals(expected = "Slow down.", actual = phone.status.problem)
            server.answerInstead = { null }
            phone.addHabit("Read")
            val before = rounds

            moment(5.seconds)
            clock.advance(Duration.ofSeconds(5))
            assertFalse(phone.store.sync.syncNow())

            assertEquals(expected = before, actual = rounds)
            assertEquals(
                expected = "The server asked to wait. Syncing again in 36 seconds.",
                actual = phone.status.problem,
            )
            moment(35.seconds)
            assertEquals(expected = before + 1, actual = rounds)
            assertNull(phone.status.problem)
            assertEquals(expected = 1, actual = account.habits.size)
        }

    @Test
    public fun `how long is left is rounded up`() {
        val words = listOf(0.seconds, 39.seconds, 58.seconds, 59.seconds, 61.seconds, 179.seconds, 180.seconds)
            .map(::inWords)

        assertEquals(
            expected = listOf(
                "1 second",
                "40 seconds",
                "59 seconds",
                "1 minute",
                "2 minutes",
                "3 minutes",
                "4 minutes",
            ),
            actual = words,
        )
    }

    @Test
    public fun `an app that is too old goes on without the server until it is updated`(): Unit = syncTest {
        val phone = signedInPhone()
        server.answerInstead = {
            FakeAnswer(status = 426, body = """{"detail":"Update the app.","code":"app_outdated"}""")
        }
        phone.store.sync.syncNow()
        assertTrue(phone.status.updateRequired)
        val before = rounds

        phone.addHabit("Read")
        moment(5.minutes)
        assertEquals(expected = before, actual = rounds)
        assertEquals(expected = "Update the app.", actual = phone.status.problem)

        server.answerInstead = { null }
        assertTrue(phone.store.sync.syncNow())
        assertFalse(phone.status.updateRequired)
        assertEquals(expected = 1, actual = account.habits.size)
        moment(1.minutes)
        assertEquals(expected = before + 2, actual = rounds)
    }

    @Test
    public fun `offline is shown, and gone with the next round`(): Unit = syncTest {
        val phone = signedInPhone()
        val syncedAt = assertNotNull(phone.status.lastSyncedAt)
        server.online = false
        phone.addHabit("Read")
        moment()
        assertTrue(phone.status.offline && phone.status.problem != null)
        assertEquals(expected = syncedAt, actual = phone.status.lastSyncedAt)

        server.online = true
        moment(1.minutes)

        assertFalse(phone.status.offline)
        assertNull(phone.status.problem)
        assertEquals(expected = 1, actual = account.habits.size)
    }

    @Test
    public fun `a guest and a signed-out phone never ask the server`(): Unit = syncTest {
        val phone = phone()
        assertFalse(phone.store.sync.syncNow())
        phone.store.startGuest().saved()
        phone.addHabit("Read")
        moment(5.minutes)

        assertFalse(phone.store.sync.syncNow())
        assertTrue(server.requests.isEmpty())
        assertEquals(expected = SyncStatus(), actual = phone.status)
    }
}
