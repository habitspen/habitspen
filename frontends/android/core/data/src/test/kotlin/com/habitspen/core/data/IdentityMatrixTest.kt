package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.StoredSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OTHER_ACCOUNT = 99L

/** Whose sign-in is used after each open: one test per row of 04c §1.2 (AC-08). */
public class IdentityMatrixTest {

    @Test
    public fun `a guest stays a guest, and a sign-in left behind goes`(): Unit = syncTest {
        val phone = phone()
        phone.store.startGuest().saved()
        phone.sessions.save(StoredSession(server = server.address, userId = 1, token = "left"))

        phone.restart()
        moment()

        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertNull(phone.sessions.read())
        assertTrue(server.requests.isEmpty())
    }

    @Test
    public fun `the account's own sign-in goes on`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")

        phone.restart()
        moment()

        assertEquals(expected = Mode.SIGNED_IN, actual = phone.snapshot.meta.mode)
        assertEquals(expected = EMAIL, actual = phone.snapshot.meta.userEmail)
        assertEquals(expected = listOf("Read"), actual = account.habits.map { it.name })
        assertNull(phone.snapshot.meta.sessionEnded)
    }

    @Test
    public fun `without a sign-in every row stays`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        phone.sessions.clear()
        val asked = server.requests.size

        phone.restart()
        moment()

        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertEquals(expected = listOf("Read"), actual = phone.snapshot.habits.map { it.name })
        assertNull(phone.snapshot.meta.sessionEnded)
        assertEquals(expected = asked, actual = server.requests.size)
    }

    @Test
    public fun `a sign-in of somebody else, or for another server, is dropped and every row stays`(): Unit = syncTest {
        val strangers = listOf(
            StoredSession(server = server.address, userId = OTHER_ACCOUNT, token = "theirs"),
            StoredSession(server = "https://other.example", userId = 1, token = "elsewhere"),
        )
        server.addAccount(EMAIL)
        for (stranger in strangers) {
            val phone = signedInPhone()
            phone.addHabit("Read")
            phone.sessions.save(stranger)
            val asked = server.requests.size

            phone.restart()
            moment()

            assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
            assertEquals(expected = SessionEnd.SIGNED_OUT, actual = phone.snapshot.meta.sessionEnded)
            assertEquals(expected = listOf("Read"), actual = phone.snapshot.habits.map { it.name })
            assertNull(phone.sessions.read())
            assertEquals(expected = asked, actual = server.requests.size)
            assertEquals(expected = server.address, actual = phone.meta(MetaKey.SERVER_URL))
        }
    }

    @Test
    public fun `an empty phone has no use for a sign-in`(): Unit = syncTest {
        val phone = phone()
        phone.sessions.save(StoredSession(server = server.address, userId = 1, token = "left"))

        phone.restart()
        moment()

        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertNull(phone.sessions.read())
        assertNull(phone.snapshot.meta.sessionEnded)
        assertTrue(server.requests.isEmpty())
    }
}
