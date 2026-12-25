package com.habitspen.feature.auth.reset

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.testing.FakeAnswer
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testing.access
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EMAIL = "someone@example.com"
private const val CODE = "POST /auth/password/code"

/** A new password by code, against a server in memory (AC-04; `reset_code_screen_test.dart`). */
class ResetViewModelsTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val clock = MutableClock(date = LocalDate.of(2026, 12, 25), time = LocalTime.NOON)

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun onServer(body: suspend TestScope.(HabitStore, FakeServer) -> Unit) = runTest(dispatcher) {
        val server = FakeServer(scope = this, clock = clock)
        TempHabitStore.create(clock = clock, dispatcher = dispatcher, server = server.access(dispatcher)).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            body(temp.store, server)
        }
    }

    private fun TestScope.settle() {
        repeat(5) {
            advanceTimeBy(5)
            runCurrent()
        }
    }

    private fun TestScope.wait(millis: Long) {
        advanceTimeBy(millis)
        settle()
    }

    private fun FakeServer.answer(route: String, status: Int, body: String, retryAfter: Int? = null) {
        answerInstead = { FakeAnswer(status, body, retryAfter = retryAfter).takeIf { _ -> it.asked == route } }
    }

    private fun HabitStore.codeModel() =
        ResetCodeViewModel(store = this, clock = clock, server = "https://habits.example", email = EMAIL)

    @Test
    fun `an empty address is asked for, and a given one gets a code`() = onServer { store, server ->
        server.answer("POST /auth/password/forgot", 202, """{"detail": "Sent."}""")
        val model = ForgotPasswordViewModel(
            store = store,
            clock = clock,
            server = server.address,
            email = "",
            saved = SavedStateHandle(),
        )

        model.onEvent(ForgotEvent.Send)
        assertEquals(expected = ResetMistake.NoEmail, actual = model.state.value.mistake)
        model.onEvent(ForgotEvent.Typed(" $EMAIL "))
        model.onEvent(ForgotEvent.Send)
        settle()

        assertEquals(expected = EMAIL, actual = model.state.value.codeSentTo)
        model.onEvent(ForgotEvent.Opened)
        assertNull(model.state.value.codeSentTo)
    }

    @Test
    fun `too many codes count down`() = onServer { store, server ->
        val said = """{"detail": "Too many requests. Try again in 30 seconds."}"""
        server.answer("POST /auth/password/forgot", 429, said, retryAfter = 30)
        val model = ForgotPasswordViewModel(
            store = store,
            clock = clock,
            server = server.address,
            email = EMAIL,
            saved = SavedStateHandle(),
        )

        model.onEvent(ForgotEvent.Send)
        settle()
        assertEquals(expected = 30, actual = model.state.value.wait)

        wait(10_000)
        assertEquals(
            expected = ResetMistake.Said("Too many requests. Try again in 20 seconds."),
            actual = model.state.value.mistake,
        )
        wait(20_000)
        assertEquals(expected = 0, actual = model.state.value.wait)
        assertNull(model.state.value.mistake)
    }

    @Test
    fun `the sixth digit checks by itself and the right code goes on after the word`() = onServer { store, server ->
        server.answer(CODE, 200, """{"token": "ticket"}""")
        val model = store.codeModel()

        model.onEvent(CodeEvent.Typed("123456"))
        assertEquals(expected = CodePhase.IDLE, actual = model.state.value.phase)
        wait(150)
        assertEquals(expected = CodePhase.ACCEPTED, actual = model.state.value.phase)
        assertNull(model.state.value.ticket)
        wait(1_300)

        assertNotNull(model.state.value.ticket)
    }

    @Test
    fun `a wrong code is spelled out, then the boxes empty and say why`() = onServer { store, server ->
        server.answer(CODE, 400, """{"detail": "That code isn't right.", "code": "code_wrong"}""")
        val model = store.codeModel()

        model.onEvent(CodeEvent.Typed("000000"))
        wait(150)
        assertEquals(expected = CodePhase.FAILED, actual = model.state.value.phase)
        model.onEvent(CodeEvent.Typed("1"))
        assertEquals(expected = "000000", actual = model.state.value.code)
        wait(1_400)

        assertEquals(expected = CodePhase.IDLE, actual = model.state.value.phase)
        assertEquals(expected = "", actual = model.state.value.code)
        assertEquals(expected = ResetMistake.Said("That code isn't right."), actual = model.state.value.mistake)
    }

    @Test
    fun `any other trouble empties the boxes at once`() = onServer { store, server ->
        server.answer(CODE, 429, """{"detail": "Too many tries. Try again in 2 minutes."}""", retryAfter = 120)
        val model = store.codeModel()

        model.onEvent(CodeEvent.Typed("000000"))
        wait(150)

        assertEquals(expected = CodePhase.IDLE, actual = model.state.value.phase)
        assertEquals(expected = "", actual = model.state.value.code)
        assertEquals(expected = 120, actual = model.state.value.resendWait)
        wait(120_000)
        assertEquals(expected = CodeNote.TRY_NOW, actual = model.state.value.note)
        assertNull(model.state.value.mistake)
    }

    @Test
    fun `verify with too few digits says what to enter`() = onServer { store, _ ->
        val model = store.codeModel()

        model.onEvent(CodeEvent.Typed("12a3"))
        model.onEvent(CodeEvent.Typed("123"))
        model.onEvent(CodeEvent.Check)

        assertEquals(expected = ResetMistake.ShortCode, actual = model.state.value.mistake)
    }

    @Test
    fun `a new code may be asked for after a minute`() = onServer { store, server ->
        server.answer("POST /auth/password/forgot", 202, """{"detail": "Sent."}""")
        val model = store.codeModel()
        model.onEvent(CodeEvent.Resend)
        settle()
        assertNull(model.state.value.note)

        wait(60_000)
        model.onEvent(CodeEvent.Resend)
        settle()

        assertEquals(expected = CodeNote.SENT_AGAIN, actual = model.state.value.note)
        assertTrue(model.state.value.resendWait > 50)
    }

    @Test
    fun `the two passwords must match, and the server has the last word`() = onServer { store, server ->
        server.answer(CODE, 200, """{"token": "ticket"}""")
        val code = store.codeModel()
        code.onEvent(CodeEvent.Typed("123456"))
        wait(2_000)
        val ticket = assertNotNull(code.state.value.ticket)
        val model = NewPasswordViewModel(store = store, server = server.address, ticket = ticket)

        model.onEvent(NewPasswordEvent.Submit)
        assertEquals(expected = ResetMistake.NoPassword, actual = model.state.value.mistake)
        model.onEvent(NewPasswordEvent.Typed("long-enough"))
        model.onEvent(NewPasswordEvent.Submit)
        assertEquals(expected = ResetMistake.Mismatch, actual = model.state.value.mistake)

        server.answer("POST /auth/password/reset", 200, """{"detail": "Changed."}""")
        model.onEvent(NewPasswordEvent.TypedRepeat("long-enough"))
        model.onEvent(NewPasswordEvent.Submit)
        settle()

        assertEquals(expected = NewPasswordStep.DONE, actual = model.state.value.step)
        assertEquals(expected = "", actual = model.state.value.password)
    }

    @Test
    fun `a code older than half an hour is gone`() = onServer { store, server ->
        server.answer(CODE, 200, """{"token": "ticket"}""")
        val code = store.codeModel()
        code.onEvent(CodeEvent.Typed("123456"))
        wait(2_000)
        val model = NewPasswordViewModel(
            store = store,
            server = server.address,
            ticket = assertNotNull(code.state.value.ticket),
        )
        server.answer("POST /auth/password/reset", 400, """{"detail": "Gone.", "code": "link_gone"}""")

        model.onEvent(NewPasswordEvent.Typed("long-enough"))
        model.onEvent(NewPasswordEvent.TypedRepeat("long-enough"))
        model.onEvent(NewPasswordEvent.Submit)
        settle()

        assertEquals(expected = NewPasswordStep.EXPIRED, actual = model.state.value.step)
    }
}
