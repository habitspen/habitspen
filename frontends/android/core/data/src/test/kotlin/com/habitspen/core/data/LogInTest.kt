package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.model.StoredSession
import com.habitspen.core.testing.FakeAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val OTHER_EMAIL = "kim@example.com"

/** Logging in, and what else can be asked without a sign-in (AC-01 to AC-04). */
public class LogInTest {

    @Test
    public fun `logging in brings the account onto the phone`(): Unit = syncTest {
        server.addAccount(EMAIL).apply {
            name = "Sam"
            put(habitWire(id = uuid(1), name = "Read", at = 5))
            put(entryWire(habit = uuid(1), day = "2026-06-10", value = 100, at = 6))
        }
        val phone = phone()

        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn(email = "  $EMAIL "))

        assertEquals(expected = Mode.SIGNED_IN, actual = phone.snapshot.meta.mode)
        assertTrue(phone.status.running && phone.status.firstDownload)
        moment()
        val meta = phone.snapshot.meta
        assertEquals(expected = "Sam", actual = meta.userName)
        assertEquals(expected = EMAIL, actual = meta.userEmail)
        assertEquals(expected = server.address, actual = meta.server)
        assertEquals(expected = false, actual = meta.signInEmails)
        assertEquals(expected = listOf("Read"), actual = phone.snapshot.habits.map { it.name })
        assertEquals(expected = 1, actual = phone.snapshot.logs.size)
        assertNull(phone.meta(MetaKey.INITIAL_SYNC))
        val session = assertNotNull(phone.sessions.read())
        assertEquals(expected = server.address to account.id, actual = session.server to session.userId)
        phone.assertShowsItsFile()
    }

    @Test
    public fun `a wrong password, a wrong address and no connection change nothing`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone()

        val wrong = assertIs<LogInResult.Failed>(phone.logIn(password = "wrong"))
        val nowhere = phone.store.account.logIn(server = " ", email = EMAIL, password = "right")
        server.online = false
        val offline = assertIs<LogInResult.Failed>(phone.logIn())

        assertTrue(wrong.problem.message.isNotEmpty() && !wrong.problem.offline)
        assertEquals(
            expected = "Enter the server address.",
            actual = assertIs<LogInResult.Failed>(nowhere).problem.message,
        )
        assertTrue(offline.problem.offline)
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertNull(phone.meta(MetaKey.USER_ID))
        assertNull(phone.sessions.read())
    }

    @Test
    public fun `a sign-in that can't be saved changes nothing and ends on the server`(): Unit = syncTest {
        server.addAccount(EMAIL)
        val phone = phone(sessions = ForgetfulSessionStore())

        val result = assertIs<LogInResult.Failed>(phone.logIn())
        moment()

        assertEquals(expected = "Couldn't save your sign-in on this phone. Try again.", actual = result.problem.message)
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertNull(phone.meta(MetaKey.USER_ID))
        assertEquals(expected = 0, actual = server.sessionCount(EMAIL))
    }

    @Test
    public fun `the same account keeps what wasn't sent`(): Unit = syncTest {
        val phone = signedInPhone()
        server.online = false
        phone.addHabit("Read")
        moment()
        server.online = true
        server.endSessions(EMAIL)
        phone.store.sync.syncNow()
        moment()
        assertEquals(expected = SessionEnd.SIGNED_OUT, actual = phone.snapshot.meta.sessionEnded)

        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn())
        moment()

        assertNull(phone.snapshot.meta.sessionEnded)
        assertEquals(expected = listOf("Read"), actual = phone.snapshot.habits.map { it.name })
        assertEquals(expected = listOf("Read"), actual = account.habits.map { it.name })
        assertEquals(expected = 0, actual = phone.waiting())
    }

    @Test
    public fun `another account starts on an empty phone`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.addAccount(OTHER_EMAIL).put(habitWire(id = uuid(2), name = "Swim", at = 5))

        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn(email = OTHER_EMAIL))
        moment()

        assertEquals(expected = listOf("Swim"), actual = phone.snapshot.habits.map { it.name })
        assertEquals(expected = OTHER_EMAIL, actual = phone.snapshot.meta.userEmail)
        assertEquals(expected = listOf("Read"), actual = account.habits.map { it.name })
        assertEquals(expected = listOf("Swim"), actual = server.account(OTHER_EMAIL).habits.map { it.name })
        assertTrue(phone.snapshot.meta.welcomeSeen)
    }

    @Test
    public fun `signing up, and logging in once the address is confirmed`(): Unit = syncTest {
        val phone = phone()
        val door = phone.store.account

        assertIs<Answer.Ok<ServerFeatures>>(door.features(server.address))
        assertIs<Answer.Ok<String>>(
            door.signUp(server = server.address, email = " $EMAIL ", password = "right", name = " Sam "),
        )
        assertTrue(phone.snapshot.meta.welcomeSeen)
        assertNull(phone.snapshot.meta.guestPendingEmail)
        assertEquals(expected = "Sam", actual = account.name)
        assertEquals(expected = "email_unverified", actual = assertIs<LogInResult.Failed>(phone.logIn()).problem.code)

        account.confirmed = true
        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn())
    }

    @Test
    public fun `the emails and a new password`(): Unit = syncTest {
        val door = phone().store.account
        server.answerInstead = { request ->
            when (request.asked) {
                "POST /auth/password/code" -> if ("123456" in request.body) {
                    FakeAnswer(status = 200, body = """{"token":"ticket"}""")
                } else {
                    FakeAnswer(status = 400, body = """{"detail":"That code isn't right.","code":"code_wrong"}""")
                }

                "POST /auth/password/reset" -> FakeAnswer(status = 204)

                else -> FakeAnswer(status = 200, body = """{"detail":"Check your email."}""")
            }
        }

        assertEquals(
            expected = Answer.Ok("Check your email."),
            actual = door.resendConfirmation(server = server.address, email = EMAIL),
        )
        assertEquals(
            expected = Answer.Ok("Check your email."),
            actual = door.sendResetCode(server = server.address, email = EMAIL),
        )
        val wrong = door.checkResetCode(server = server.address, email = EMAIL, code = "000000")
        assertEquals(expected = "code_wrong", actual = assertIs<Answer.No>(wrong).problem.code)
        val ticket = door.checkResetCode(server = server.address, email = EMAIL, code = "123456")
        val changed = door.resetPassword(
            server = server.address,
            ticket = assertIs<Answer.Ok<ResetTicket>>(ticket).value,
            password = "another",
        )
        assertIs<Answer.Ok<Unit>>(changed)
        assertTrue("ticket" in server.requests.last().body && "another" in server.requests.last().body)
    }

    @Test
    public fun `a server that answers too many requests says how long to wait`(): Unit = syncTest {
        server.addAccount(EMAIL)
        server.answerInstead = { FakeAnswer(status = 429, body = """{"detail":"Too many."}""", retryAfter = 40) }

        val problem = assertIs<LogInResult.Failed>(phone().logIn()).problem

        assertEquals(expected = "Too many.", actual = problem.message)
        assertEquals(expected = 40, actual = problem.retryAfter?.inWholeSeconds)
    }

    @Test
    public fun `the account's name and address are asked for again`(): Unit = syncTest {
        val phone = signedInPhone()
        account.name = "Samira"
        account.signInEmails = true

        phone.store.account.refresh()

        assertEquals(expected = "Samira", actual = phone.snapshot.meta.userName)
        assertEquals(expected = true, actual = phone.snapshot.meta.signInEmails)
    }
}

/** Android's store refuses to write. */
private class ForgetfulSessionStore : SessionStore {
    override suspend fun read(): StoredSession? = null

    override suspend fun save(session: StoredSession): Boolean = false

    override suspend fun clear() = Unit

    override suspend fun deviceId(): String = "phone"
}
