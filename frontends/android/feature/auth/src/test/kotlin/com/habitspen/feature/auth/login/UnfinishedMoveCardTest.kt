package com.habitspen.feature.auth.login

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testing.access
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

private const val OWNER = "sam@example.com"
private const val OTHER = "kim@example.com"

/** A guest's data that never reached its account is asked about before it goes (C14, SY-05, T-19). */
// Reason: the test clock of coroutines is experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class UnfinishedMoveCardTest {
    private val dispatcher = StandardTestDispatcher()
    private val clock = MutableClock()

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
        private val io: CoroutineDispatcher,
    ) {
        private var model = open()

        val state: LogInUiState
            get() = model.state.value

        val mode: Mode
            get() = assertIs<StoreState.Ready>(store.state.value).snapshot.meta.mode

        /** A new look at the page, as after coming back to it. */
        fun open(): LogInViewModel {
            model = LogInViewModel(store, clock, SavedStateHandle(), {}, false, io)
            settle()
            return model
        }

        fun send(event: LogInEvent) {
            model.onEvent(event)
            settle()
        }

        fun logIn(email: String) {
            send(LogInEvent.Typed(LogInField.EMAIL, email))
            send(LogInEvent.Typed(LogInField.PASSWORD, "right"))
            send(LogInEvent.Submit)
        }

        fun settle() {
            repeat(5) {
                scope.advanceTimeBy(20)
                scope.runCurrent()
            }
        }
    }

    /** A guest whose move the server cut short by ending the sign-in: signed out, the data still here. */
    private fun onStuckPhone(body: suspend Page.() -> Unit) = runTest(dispatcher) {
        val server = FakeServer(scope = this, clock = clock)
        TempHabitStore.create(clock = clock, dispatcher = dispatcher, server = server.access(dispatcher)).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            temp.store.sync.appOpened()
            temp.store.startGuest()
            temp.store.habits.add(
                NewHabit(
                    name = "Read",
                    kind = HabitKind.CHECK,
                    weekdays = WeekdayMask.EVERY_DAY,
                    startDate = LocalDate.of(2026, 12, 1),
                ),
            )
            val page = Page(scope = this, store = temp.store, server = server, clock = clock, io = dispatcher)
            server.addAccount(OWNER)
            server.addAccount(OTHER)
            server.meanwhile = {
                if (server.asked.count("POST /sync"::equals) == 1) server.endSessions(OWNER)
            }
            page.logIn(OWNER)
            page.send(LogInEvent.AddPhoneData)
            // The move runs with the next round of the sync.
            advanceTimeBy(2_000)
            runCurrent()
            server.meanwhile = { }
            assertEquals(expected = Mode.SIGNED_OUT, actual = page.mode)
            page.open()
            page.body()
        }
    }

    @Test
    fun `another account waits, and Cancel changes nothing`() = onStuckPhone {
        logIn(OTHER)

        assertEquals(expected = OWNER, actual = assertIs<Question.Unfinished>(state.question).email)
        send(LogInEvent.CancelQuestion)

        assertNull(state.question)
        assertEquals(expected = Mode.SIGNED_OUT, actual = mode)
        assertEquals(expected = OWNER, actual = store.account.unfinishedMove())
    }

    @Test
    fun `Log in to finish fills in the account the data was going to`() = onStuckPhone {
        logIn(OTHER)

        send(LogInEvent.LogInToFinish)

        assertNull(state.question)
        assertEquals(expected = OWNER, actual = state.email)
        assertEquals(expected = "", actual = state.password)
    }

    @Test
    fun `Start without an account asks first, and deleting then starts a guest`() = onStuckPhone {
        send(LogInEvent.StartWithoutAccount)
        assertEquals(expected = OWNER, actual = assertIs<Question.Unfinished>(state.question).email)

        send(LogInEvent.DeleteUnfinished)

        assertEquals(expected = Mode.GUEST, actual = mode)
        assertNull(store.account.unfinishedMove())
    }

    @Test
    fun `deleting it lets the other log-in go on`() = onStuckPhone {
        logIn(OTHER)

        send(LogInEvent.DeleteUnfinished)

        assertNull(state.question)
        assertEquals(expected = Mode.SIGNED_IN, actual = mode)
        assertEquals(expected = 1, actual = server.sessionCount(OTHER))
    }
}
