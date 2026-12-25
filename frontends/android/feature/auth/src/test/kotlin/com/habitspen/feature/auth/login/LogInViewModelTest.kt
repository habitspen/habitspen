package com.habitspen.feature.auth.login

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.FakeAnswer
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testing.access
import com.habitspen.core.testing.habitNames
import com.habitspen.feature.auth.navigation.AccountMoment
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
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EMAIL = "someone@example.com"

/**
 * Logging in and signing up against a server in memory (AC-02, AC-03, AC-05, GU-03, GU-05;
 * `login_screen_test.dart`). Nothing secret is kept for later (C43).
 */
class LogInViewModelTest {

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

    private class Page(
        private val scope: TestScope,
        val store: HabitStore,
        val server: FakeServer,
        private val clock: MutableClock,
        private val dispatcher: TestDispatcher,
    ) {
        private val heard = mutableListOf<AccountMoment>()
        val moments: List<AccountMoment>
            get() = heard
        val saved = SavedStateHandle()
        var model = open()

        val state: LogInUiState
            get() = model.state.value

        val mode: Mode
            get() = assertIs<StoreState.Ready>(store.state.value).snapshot.meta.mode

        fun open(signUp: Boolean = false): LogInViewModel {
            model = LogInViewModel(store, clock, saved, { heard += it }, signUp, dispatcher)
            settle()
            return model
        }

        fun send(event: LogInEvent) {
            model.onEvent(event)
            settle()
        }

        fun type(email: String = EMAIL, password: String = "right") {
            send(LogInEvent.Typed(LogInField.EMAIL, email))
            send(LogInEvent.Typed(LogInField.PASSWORD, password))
        }

        fun settle() {
            repeat(5) {
                scope.advanceTimeBy(20)
                scope.runCurrent()
            }
        }

        fun wait(seconds: Int) {
            scope.advanceTimeBy(seconds * 1_000L)
            scope.runCurrent()
        }
    }

    /** As many active habits as an account may hold. */
    private fun fullAccount(): String = (1..512).joinToString(separator = ",", prefix = "[", postfix = "]") {
        val id = "00000000-0000-4000-8000-" + "$it".padStart(length = 12, padChar = '0')
        """{"id":"$id","name":"Habit $it","kind":"check","schedule":[{"start":"2026-06-01","weekdays":127}],""" +
            """"start_date":"2026-06-01","updated_at":5}"""
    }

    private fun onPage(guest: Boolean = false, body: suspend Page.() -> Unit) = runTest(dispatcher) {
        val server = FakeServer(scope = this, clock = clock)
        TempHabitStore.create(clock = clock, dispatcher = dispatcher, server = server.access(dispatcher)).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            if (guest) temp.store.startGuest()
            Page(this, temp.store, server, clock, dispatcher).body()
        }
    }

    private suspend fun Page.addHabit() {
        val read = NewHabit(
            name = "Read",
            kind = HabitKind.CHECK,
            weekdays = WeekdayMask.EVERY_DAY,
            startDate = LocalDate.of(2026, 12, 1),
        )
        store.habits.add(read)
        settle()
    }

    @Test
    fun `empty fields are said, and nothing is sent`() = onPage {
        val before = server.requests.size

        send(LogInEvent.Submit)

        assertEquals(expected = Mistake(Words.Empty, Blame.BOTH), actual = state.mistake)
        assertEquals(expected = before, actual = server.requests.size)
    }

    @Test
    fun `a new password of seven characters is too short`() = onPage {
        send(LogInEvent.SwitchMode(true))
        type(password = "1234567")

        send(LogInEvent.Submit)

        assertEquals(expected = Mistake(Words.ShortPassword, Blame.PASSWORD), actual = state.mistake)
    }

    @Test
    fun `logging in enters the account and tells the app`() = onPage {
        server.addAccount(EMAIL)
        type(email = "  $EMAIL ")

        send(LogInEvent.Submit)

        assertTrue(state.isDone)
        assertEquals(
            expected = listOf(AccountMoment.LoggingIn, AccountMoment.LoggedIn(moving = false)),
            actual = moments,
        )
    }

    @Test
    fun `a wrong password marks both fields and keeps what was typed`() = onPage {
        server.addAccount(EMAIL)
        type(password = "wrong-one")

        send(LogInEvent.Submit)

        assertEquals(expected = Mistake(Words.Said("Incorrect email or password"), Blame.BOTH), actual = state.mistake)
        assertEquals(expected = "wrong-one", actual = state.password)
        assertFalse(state.isDone)
    }

    @Test
    fun `an unconfirmed address is offered a new link, and waits a minute for the next one`() = onPage {
        server.addAccount(EMAIL).confirmed = false
        server.answerInstead = {
            FakeAnswer(200, """{"detail": "A new link is on its way."}""").takeIf { _ -> "resend" in it.asked }
        }
        type()

        send(LogInEvent.Submit)
        assertTrue(state.mistake?.isUnconfirmed == true)
        send(LogInEvent.SendNewLink)

        assertEquals(expected = Note.Said("A new link is on its way."), actual = state.note)
        assertEquals(expected = 60, actual = state.resendWait)
        wait(60)
        assertEquals(expected = 0, actual = state.resendWait)
    }

    @Test
    fun `too many tries count down and then say so`() = onPage {
        server.answerInstead = {
            FakeAnswer(429, """{"detail": "Too many attempts. Try again in 30 seconds."}""", retryAfter = 30)
                .takeIf { _ -> it.asked == "POST /auth/login" }
        }
        type()

        send(LogInEvent.Submit)
        assertEquals(expected = 30, actual = state.submitWait)
        val sent = server.requests.size
        send(LogInEvent.Submit)
        assertEquals(expected = sent, actual = server.requests.size)

        wait(30)
        assertEquals(expected = 0, actual = state.submitWait)
        assertNull(state.mistake)
        assertEquals(expected = Note.TryAgainNow, actual = state.note)
    }

    @Test
    fun `signing up shows where the link went and forgets the password`() = onPage {
        send(LogInEvent.SwitchMode(true))
        send(LogInEvent.Typed(LogInField.NAME, "Sam"))
        type(password = "long-enough")

        send(LogInEvent.Submit)

        assertEquals(expected = EMAIL, actual = state.sentTo)
        assertEquals(expected = "", actual = state.password)
        assertEquals(expected = 60, actual = state.resendWait)
        send(LogInEvent.BackToLogIn)
        assertNull(state.sentTo)
        assertFalse(state.signUp)
        assertEquals(expected = EMAIL, actual = state.email)
    }

    @Test
    fun `no password is ever kept for later`() = onPage {
        server.addAccount(EMAIL)
        type(password = "secret-words")
        send(LogInEvent.Submit)

        val kept = saved.keys().map { saved.get<Any?>(it) }

        assertTrue(kept.none { it?.toString().orEmpty().contains("secret-words") }, "kept: $kept")
        assertFalse("password" in saved.keys())
    }

    @Test
    fun `what was typed comes back, without the password`() = onPage {
        send(LogInEvent.SwitchMode(true))
        send(LogInEvent.Typed(LogInField.NAME, "Sam"))
        type(password = "long-enough")

        open()

        assertTrue(state.signUp)
        assertEquals(expected = "Sam", actual = state.name)
        assertEquals(expected = EMAIL, actual = state.email)
        assertEquals(expected = "", actual = state.password)
    }

    @Test
    fun `a guest with data is asked first, and Cancel leaves the phone as it was`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        addHabit()
        type()

        send(LogInEvent.Submit)
        val question = assertIs<Question.Bring>(state.question)
        assertEquals(expected = EMAIL, actual = question.email)
        assertEquals(expected = Mode.GUEST, actual = mode)

        send(LogInEvent.CancelQuestion)

        assertNull(state.question)
        assertEquals(expected = Mode.GUEST, actual = mode)
        assertEquals(expected = 0, actual = server.sessionCount(EMAIL))
    }

    @Test
    fun `a guest's data moves into the account it chose`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        addHabit()
        type()
        send(LogInEvent.Submit)

        send(LogInEvent.AddPhoneData)

        assertNull(state.question)
        assertTrue(state.isDone)
        assertEquals(expected = AccountMoment.LoggedIn(moving = true), actual = moments.last())
        assertEquals(expected = listOf("Read"), actual = server.account(EMAIL).habitNames())
    }

    @Test
    fun `using only the account asks a second time`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        addHabit()
        type()
        send(LogInEvent.Submit)

        send(LogInEvent.AskToRemove)
        assertTrue(assertIs<Question.Bring>(state.question).isRemoving)
        send(LogInEvent.BackInQuestion)
        assertFalse(assertIs<Question.Bring>(state.question).isRemoving)
        send(LogInEvent.AskToRemove)
        send(LogInEvent.RemoveAndLogIn)

        assertEquals(expected = AccountMoment.LoggedIn(moving = false), actual = moments.last())
        assertEquals(expected = emptyList<String>(), actual = server.account(EMAIL).habitNames())
        assertEquals(expected = emptyList(), actual = assertIs<StoreState.Ready>(store.state.value).snapshot.habits)
    }

    @Test
    fun `an account with no room says so on the card, and the phone stays a guest's`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        server.answerInstead = { request -> FakeAnswer(200, fullAccount()).takeIf { request.asked == "GET /habits" } }
        addHabit()
        type()
        send(LogInEvent.Submit)

        send(LogInEvent.AddPhoneData)

        val question = assertIs<Question.Bring>(state.question)
        assertEquals(
            expected = "Your account has room for 0 more active habits; this phone has 1. Nothing was moved.",
            actual = question.problem,
        )
        assertFalse(question.isBusy)
        assertEquals(expected = Mode.GUEST, actual = mode)
    }

    @Test
    fun `a backup may be saved before the phone's data goes, and the toast knows how it went`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        addHabit()
        type()
        send(LogInEvent.Submit)
        send(LogInEvent.AskToRemove)
        val file = ByteArrayOutputStream()

        send(LogInEvent.SaveBackup(BackupTarget({ file }, { ByteArrayInputStream(file.toByteArray()) }, {})))

        assertEquals(expected = true, actual = state.backup?.isSaved)
        assertTrue("Read" in file.toString("UTF-8"))

        send(LogInEvent.SaveBackup(BackupTarget({ null }, { null }, {})))

        assertEquals(expected = false, actual = state.backup?.isSaved)
        assertEquals(expected = Mode.GUEST, actual = mode)
    }

    @Test
    fun `an empty guest phone logs in without a question`() = onPage(guest = true) {
        server.addAccount(EMAIL)
        type()

        send(LogInEvent.Submit)

        assertNull(state.question)
        assertEquals(expected = AccountMoment.LoggedIn(moving = false), actual = moments.last())
    }

    @Test
    fun `Start without an account makes a guest's phone`() = onPage {
        send(LogInEvent.StartWithoutAccount)

        assertEquals(expected = Mode.GUEST, actual = mode)
    }
}
