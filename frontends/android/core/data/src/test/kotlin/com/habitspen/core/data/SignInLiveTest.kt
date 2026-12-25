package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.StoredSession
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Logging in, being offline and a deleted account, against a real server (AC-02, AC-07, SY-03). */
public class SignInLiveTest {
    @Test
    public fun `a wrong password is reported as such`(): Unit = liveTest {
        val phone = phone()

        val result = phone.logIn(secret = "definitely wrong").become<LogInResult.Failed>()

        assertEquals(expected = "Incorrect email or password", actual = result.problem.message)
        assertFalse(result.problem.offline)
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
    }

    @Test
    public fun `an unreachable server is reported as offline, and nothing is lost`(): Unit = liveTest {
        val phone = signedInPhone()
        val nowhere = "http://127.0.0.1:9"
        val session = requireNotNull(phone.sessions.read())
        phone.write { meta.set(MetaKey.SERVER_URL, nowhere) }
        phone.sessions.save(StoredSession(server = nowhere, userId = session.userId, token = "anything"))
        phone.restart()
        val waitingBefore = phone.waiting()

        val habit = phone.addHabit("Offline", start = today)
        phone.store.logEntry(habit.id, today, value = 100).saved()

        assertFalse(phone.trySync())
        assertTrue(phone.status.offline)
        assertEquals(expected = 2, actual = phone.waiting() - waitingBefore)
        val offline = phone.snapshot.dayView(today).items.single { it.habit.id == habit.id }
        assertEquals(expected = 100, actual = offline.value)
    }

    @Test
    public fun `the phone of a deleted account is signed out and emptied`(): Unit = liveTest {
        val gone = "deleted.phone@example.com"
        simulate("account", gone)
        val phone = signedInPhone(address = gone, secret = THROWAWAY)
        phone.store.routines.add(NewRoutine(name = "Synced before"), habits = emptySet()).saved()
        phone.sync()
        assertEquals(expected = 0, actual = phone.waiting())

        // Another device deletes the account. Meanwhile the phone made one more change.
        val web = signedInPhone(address = gone, secret = THROWAWAY)
        assertEquals(expected = Answer.Ok(Unit), actual = web.store.account.actions.deleteAccount(THROWAWAY))
        phone.store.routines.add(NewRoutine(name = "Made after"), habits = emptySet()).saved()
        phone.trySync()
        eventually("the phone is signed out") { phone.snapshot.meta.mode == Mode.SIGNED_OUT }

        assertEquals(expected = SessionEnd.ACCOUNT_DELETED, actual = phone.snapshot.meta.sessionEnded)
        assertNull(phone.sessions.read())
        assertTrue(phone.snapshot.routines.isEmpty())
        assertEquals(expected = 0, actual = phone.waiting())
        assertNull(phone.snapshot.meta.userEmail)
        // Kept for the next time.
        assertEquals(expected = url, actual = phone.snapshot.meta.server)
        assertEquals(expected = SessionEnd.DELETED_HERE, actual = web.snapshot.meta.sessionEnded)
        phone.logIn(address = gone, secret = THROWAWAY).become<LogInResult.Failed>()
    }
}
