package com.habitspen.feature.auth.welcome

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StoreState
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Starting from Welcome, and the preview's own day (`welcome_screen_test.dart`). */
class WelcomeViewModelTest {

    private val dispatcher: TestDispatcher = StandardTestDispatcher()
    private val clock = MutableClock(date = LocalDate.of(2026, 12, 23), time = LocalTime.NOON)

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun onFreshInstall(body: suspend TestScope.(HabitStore, WelcomeViewModel) -> Unit) = runTest(dispatcher) {
        TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            body(temp.store, WelcomeViewModel(store = temp.store, clock = clock))
        }
    }

    private fun HabitStore.ready() = assertIs<StoreState.Ready>(state.value).snapshot

    @Test
    fun `the preview is scored by the real rules and touches no database`() = onFreshInstall { store, model ->
        val before = store.ready()
        assertEquals(expected = 50.0, actual = model.state.value.totals.score)

        model.onEvent(WelcomeEvent.TickDemo(DemoHabit.READ))
        assertEquals(expected = 100.0, actual = model.state.value.totals.score)
        assertTrue(model.state.value.totals.isPerfect)

        model.onEvent(WelcomeEvent.TickDemo(DemoHabit.WATER))
        model.onEvent(WelcomeEvent.TickDemo(DemoHabit.READ))
        assertEquals(expected = 0.0, actual = model.state.value.totals.score)

        advanceUntilIdle()
        assertEquals(expected = before, actual = store.ready())
    }

    @Test
    fun `after a tick of the person the demonstration changes nothing`() = onFreshInstall { _, model ->
        model.onEvent(WelcomeEvent.DemoPlayed(readDone = true))
        assertTrue(model.state.value.readDone)
        model.onEvent(WelcomeEvent.DemoPlayed(readDone = false))
        assertFalse(model.state.value.readDone)

        model.onEvent(WelcomeEvent.TickDemo(DemoHabit.WATER))
        model.onEvent(WelcomeEvent.DemoPlayed(readDone = true))

        assertFalse(model.state.value.readDone)
    }

    @Test
    fun `starting makes the phone a guest's, also after a second tap`() = onFreshInstall { store, model ->
        model.onEvent(WelcomeEvent.StartWithoutAccount)
        assertTrue(model.state.value.isStarting)
        model.onEvent(WelcomeEvent.StartWithoutAccount)
        advanceUntilIdle()

        assertEquals(expected = Mode.GUEST, actual = store.ready().meta.mode)
        assertTrue(store.ready().meta.welcomeSeen)
        // Home takes its place; the button doesn't change back on the way out.
        assertTrue(model.state.value.isStarting)
    }

    @Test
    fun `it begins again when it comes back later`() = onFreshInstall { _, model ->
        model.onEvent(WelcomeEvent.TickDemo(DemoHabit.READ))
        model.onEvent(WelcomeEvent.Shown)
        assertTrue(model.state.value.isTakenOver, "coming back to the screen keeps what was ticked")

        model.onEvent(WelcomeEvent.StartWithoutAccount)
        advanceUntilIdle()
        model.onEvent(WelcomeEvent.Shown)

        assertEquals(expected = WelcomeUiState(today = LocalDate.of(2026, 12, 23)), actual = model.state.value)
    }
}
