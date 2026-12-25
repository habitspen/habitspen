package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val STOP = "stopped here"

/** The app closed in the middle of logging out or in: the next open ends in one of the two states. */
public class WipeResumeTest {

    private val wipeSteps = listOf(
        "nothing written" to StoreStepHooks(beforeWipePending = { error(STOP) }),
        "marked" to StoreStepHooks(afterWipePending = { error(STOP) }),
        "deleted" to StoreStepHooks(afterWipeDelete = { error(STOP) }),
        "vacuumed" to StoreStepHooks(afterWipeVacuum = { error(STOP) }),
    )

    @Test
    public fun `logging out stopped at every step`() {
        for ((label, hooks) in wipeSteps) stoppedLoggingOut(label, hooks)
    }

    private fun stoppedLoggingOut(label: String, hooks: StoreStepHooks): Unit = syncTest {
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "Read", at = 5))
        val sessions = MemorySessionStore()
        val phone = phone(sessions = sessions)
        phone.logIn()
        moment()
        phone.restart(hooks = hooks)
        moment()

        assertFailsWith<IllegalStateException>(label) { phone.store.account.signOut() }
        phone.restart()
        moment()

        if (label == "nothing written") {
            assertEquals(expected = Mode.SIGNED_IN, actual = phone.snapshot.meta.mode, message = label)
            assertEquals(expected = 1, actual = phone.snapshot.habits.size, message = label)
        } else {
            assertEquals(expected = Mode.SIGNED_OUT, actual = phone.snapshot.meta.mode, message = label)
            assertTrue(phone.snapshot.habits.isEmpty(), label)
            assertNull(actual = phone.meta(MetaKey.USER_ID), message = label)
            assertNull(actual = phone.meta(MetaKey.WIPE_PENDING), message = label)
            assertNull(sessions.read(), label)
        }
        assertEquals(expected = 1, actual = account.habits.size, message = label)
    }

    @Test
    public fun `logging in to another account stopped at every step`() {
        val saved = "session saved" to StoreStepHooks(afterSessionSaved = { error(STOP) })
        for ((label, hooks) in wipeSteps + saved) stoppedLoggingIn(label, hooks)
    }

    private fun stoppedLoggingIn(label: String, hooks: StoreStepHooks): Unit = syncTest {
        val other = "kim@example.com"
        server.addAccount(EMAIL).put(habitWire(id = uuid(1), name = "Read", at = 5))
        server.addAccount(other).put(habitWire(id = uuid(2), name = "Swim", at = 5))
        val phone = phone()
        phone.logIn()
        moment()
        phone.restart(hooks = hooks)
        moment()

        assertFailsWith<IllegalStateException>(label) { phone.logIn(email = other) }
        phone.restart()
        moment()

        val names = phone.snapshot.habits.map { it.name }
        when (phone.snapshot.meta.mode) {
            Mode.SIGNED_IN -> assertEquals(expected = listOf("Swim"), actual = names, message = label)
            Mode.SIGNED_OUT -> assertTrue(names.isEmpty() || names == listOf("Read"), label)
            Mode.GUEST -> error("$label: nobody asked for a guest")
        }
        assertEquals(expected = LogInResult.LoggedIn, actual = phone.logIn(email = other))
        moment()
        assertEquals(expected = listOf("Swim"), actual = phone.snapshot.habits.map { it.name }, message = label)
        assertEquals(expected = 1, actual = server.account(other).habits.size, message = label)
        assertEquals(expected = 1, actual = account.habits.size, message = label)
    }
}
