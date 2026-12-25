package com.habitspen.core.data

import com.habitspen.core.testing.FakeAnswer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What Settings asks for the account in use (ST-02, ST-07, ST-08). */
public class AccountActionsTest {

    @Test
    public fun `the name and the choice about emails are remembered on the phone`(): Unit = syncTest {
        val phone = signedInPhone()
        val actions = phone.store.account.actions

        assertEquals(expected = Answer.Ok(Unit), actual = actions.rename("  Samira "))
        assertEquals(expected = Answer.Ok(Unit), actual = actions.setSignInEmails(true))

        assertEquals(expected = "Samira", actual = account.name)
        assertEquals(expected = "Samira", actual = phone.snapshot.meta.userName)
        assertEquals(expected = true, actual = phone.snapshot.meta.signInEmails)
    }

    @Test
    public fun `a new password and address`(): Unit = syncTest {
        val actions = signedInPhone().store.account.actions

        assertEquals(
            expected = "Wrong password",
            actual = assertIs<Answer.No>(actions.changePassword(current = "wrong", new = "new one")).problem.message,
        )
        assertEquals(expected = Answer.Ok(Unit), actual = actions.changePassword(current = "right", new = "new one"))
        assertEquals(
            expected = Answer.Ok("Check your new address."),
            actual = actions.changeEmail(email = " kim@example.com ", password = "new one"),
        )
        assertTrue("\"kim@example.com\"" in server.requests.last().body)
    }

    @Test
    public fun `deleting the account empties the phone, and a wrong password doesn't`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        val actions = phone.store.account.actions

        assertIs<Answer.No>(actions.deleteAccount("wrong"))
        assertEquals(expected = 1, actual = phone.snapshot.habits.size)
        assertEquals(expected = Answer.Ok(Unit), actual = actions.deleteAccount("right"))

        assertTrue(phone.snapshot.habits.isEmpty())
        assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode)
        assertEquals(expected = SessionEnd.DELETED_HERE, actual = phone.snapshot.meta.sessionEnded)
        assertNull(phone.sessions.read())
        assertIs<Answer.No>(actions.rename("Sam"))
    }

    @Test
    public fun `devices, activity and connections as the server lists them`(): Unit = syncTest {
        val actions = signedInPhone().store.account.actions
        server.answerInstead = { request -> ANSWERS[request.asked]?.let { FakeAnswer(status = 200, body = it) } }

        val device = assertIs<Answer.Ok<List<SignedInDevice>>>(actions.devices()).value.single()
        assertEquals(expected = "Android phone", actual = device.name)
        assertTrue(device.isThisPhone)
        val events = assertIs<Answer.Ok<AccountEvents>>(actions.activity(offset = 0, limit = 20)).value
        assertTrue(events.hasMore)
        assertEquals(expected = "Signed in", actual = events.items.single().title)
        val connections = assertIs<Answer.Ok<AiConnections>>(actions.connections()).value
        assertEquals(
            expected = setOf(AiRight.LOG_HABITS, AiRight.WRITE_HABITS),
            actual = connections.items.single().rights,
        )
    }

    @Test
    public fun `an answer that the sign-in is over ends it`(): Unit = syncTest {
        val phone = signedInPhone()
        phone.addHabit("Read")
        moment()
        server.endSessions(EMAIL)

        assertIs<Answer.No>(phone.store.account.actions.devices())

        assertEquals(expected = SessionEnd.SIGNED_OUT, actual = phone.snapshot.meta.sessionEnded)
        assertEquals(expected = 1, actual = phone.snapshot.habits.size)
    }

    private companion object {
        val ANSWERS = mapOf(
            "GET /auth/sessions" to """[{"id":"a","device_name":"Android phone","platform":"android",""" +
                """"created_at":1,"last_used_at":2,"current":true}]""",
            "GET /auth/activity" to """{"items":[{"id":1,"at":5,"kind":"login","title":"Signed in"}],"more":true}""",
            "GET /mcp/connections" to """{"connections":[{"id":"k","kind":"key","name":"Mine",""" +
                """"token_prefix":"hp_","created_at":1}]}""",
        )
    }
}
