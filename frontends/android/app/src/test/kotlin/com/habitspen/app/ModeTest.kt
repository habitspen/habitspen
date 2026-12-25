package com.habitspen.app

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WipeReason
import com.habitspen.core.security.AppLock
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testingandroid.FakeAuthenticator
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

/** Which screen the app opens with: Welcome on a fresh install only, and nothing starts by itself. */
class ModeTest {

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

    private fun onPhone(body: suspend TestScope.(HabitStore) -> Unit) = runTest(dispatcher) {
        TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { body(it.store) }
    }

    private fun modelOn(store: HabitStore): AppViewModel =
        AppViewModel(store = store, lock = AppLock(store, FakeAuthenticator()))

    @Test
    fun `a fresh install shows Welcome until the person starts`() = onPhone { store ->
        val model = modelOn(store)
        assertEquals(expected = AppScreenMode.Opening, actual = model.state.value.screenMode)

        store.open()
        advanceUntilIdle()
        assertEquals(expected = AppScreenMode.Welcome, actual = model.state.value.screenMode)

        store.startGuest()
        advanceUntilIdle()
        assertEquals(expected = AppScreenMode.Home, actual = model.state.value.screenMode)
    }

    @Test
    fun `a guest's phone opens Home at once`() = onPhone { store ->
        store.open()
        store.state.first { it is StoreState.Ready }
        store.startGuest()

        val model = modelOn(store)
        advanceUntilIdle()

        assertEquals(expected = AppScreenMode.Home, actual = model.state.value.screenMode)
    }

    @Test
    fun `after a guest deleted everything Welcome is back`() = onPhone { store ->
        store.open()
        store.state.first { it is StoreState.Ready }
        store.startGuest()
        val model = modelOn(store)

        store.wipe(WipeReason.DELETE_GUEST_DATA)
        advanceUntilIdle()

        assertEquals(expected = AppScreenMode.Welcome, actual = model.state.value.screenMode)
    }
}
