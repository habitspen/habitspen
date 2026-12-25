package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.testing.FakeAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OTHER_EMAIL = "kim@example.com"

/** A guest's data that never reached its account is asked about before it goes (choice C14). */
public class UnfinishedMoveTest {

    /** Signed out by the server before the account had come down. */
    private suspend fun SyncWorld.stuck(): SyncWorld.Phone {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.startAsGuest()
        val choice = phone.choice()
        server.meanwhile = { if (server.asked.count("GET /journal"::equals) == 2) server.endSessions(EMAIL) }
        assertEquals(
            expected = LogInResult.Moving,
            actual = phone.store.account.finishGuestLogIn(choice, addPhoneData = true),
        )
        moment()
        server.meanwhile = { }
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertEquals(expected = SessionEnd.FINISH_MOVE, actual = phone.snapshot.meta.sessionEnded)
        return phone
    }

    @Test
    public fun `the same account goes on where it stopped`(): Unit = syncTest {
        val phone = stuck()
        assertEquals(expected = EMAIL, actual = phone.store.account.unfinishedMove())
        assertEquals(expected = EMAIL, actual = phone.snapshot.meta.userEmail)

        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn())
        moment()

        assertEquals(expected = listOf("Read", "Swim"), actual = account.habitNames)
        assertNull(phone.store.account.unfinishedMove())
        assertNull(phone.meta(MetaKey.GUEST_MOVE))
    }

    @Test
    public fun `another account and a new start wait for the person`(): Unit = syncTest {
        val phone = stuck()
        server.addAccount(OTHER_EMAIL)

        assertEquals(expected = LogInResult.UnfinishedMove(EMAIL), actual = phone.logIn(email = OTHER_EMAIL))
        assertEquals(expected = WriteResult.Gone, actual = phone.store.startGuest())
        moment()

        assertEquals(expected = 2, actual = phone.snapshot.habits.size)
        assertEquals(expected = 0, actual = server.sessionCount(OTHER_EMAIL))
        phone.restart()
        assertEquals(expected = EMAIL, actual = phone.store.account.unfinishedMove())

        phone.store.startGuest(evenIfMoveUnfinished = true).saved()
        assertEquals(expected = Mode.GUEST, actual = phone.snapshot.meta.mode)
        assertTrue(phone.snapshot.habits.isEmpty())
        assertNull(phone.store.account.unfinishedMove())
    }

    @Test
    public fun `logging out in the middle of a move asks`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()
        phone.startAsGuest()
        val choice = phone.choice()
        server.answerInstead = { request ->
            FakeAnswer(status = 503).takeIf { request.asked == "POST /sync" }
        }
        phone.store.account.finishGuestLogIn(choice, addPhoneData = true)
        moment()

        assertEquals(expected = SignOutResult.MoveUnfinished(EMAIL), actual = phone.store.account.signOut())
        assertEquals(expected = 2, actual = phone.snapshot.habits.size)

        assertEquals(
            expected = SignOutResult.SignedOut,
            actual = phone.store.account.signOut(evenIfMoveUnfinished = true),
        )
        assertTrue(phone.snapshot.habits.isEmpty())
    }
}
