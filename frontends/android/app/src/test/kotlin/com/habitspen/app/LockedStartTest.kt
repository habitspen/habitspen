package com.habitspen.app

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.MemorySessionStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.ServerAccess
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.security.AppLock
import com.habitspen.core.security.AuthOutcome
import com.habitspen.core.security.AuthReason
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testingandroid.FakeAuthenticator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 12, 25)

/**
 * The lock and a tapped notification, as the app's state holder sees them: no state shows Home
 * before the lock (stage-d.md §4.2), and a link waits until it was followed (§5).
 */
class LockedStartTest {

    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
    private val clock = MutableClock(date = TODAY, time = LocalTime.NOON)

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    /** A guest with one habit; [lockOn] is how the app was left. The store is closed again. */
    private suspend fun onPhone(
        test: TestScope,
        lockOn: Boolean = true,
        body: suspend TestScope.(HabitStore) -> Unit,
    ) {
        TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            temp.store.startGuest()
            temp.store.habits.add(
                NewHabit(name = "Read", kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY),
            )
            if (lockOn) temp.store.settings.set(DeviceSetting.AppLock(true))
            test.body(temp.store)
        }
    }

    private fun HabitStore.habitId(): String = (state.value as StoreState.Ready).snapshot.habits.single().id.value

    /** AC-06, ST-05: the account uses the same lock as the guest. */
    @Test
    fun `a signed-in phone hides its picture and waits for unlock before following a reminder`() = runTest(dispatcher) {
        val server = FakeServer(backgroundScope, clock)
        val email = "sam@example.com"
        server.addAccount(email)
        val access = ServerAccess(server.api(dispatcher), MemorySessionStore())
        TempHabitStore.create(clock = clock, dispatcher = dispatcher, server = access).use { temp ->
            val store = temp.store
            store.open()
            store.state.first { it is StoreState.Ready }
            store.account.logIn(server = server.address, email = email, password = "right")
            store.settings.set(DeviceSetting.AppLock(true))
            val meta = (store.state.value as StoreState.Ready).snapshot.meta
            assertEquals(expected = Mode.SIGNED_IN, actual = meta.mode)
            assertTrue(meta.appLockEnabled)

            val lock = AppLock(store, FakeAuthenticator(AuthOutcome.SUCCESS))
            val model = AppViewModel(store, lock)
            model.onEvent(AppEvent.LinkOpened(AppLink.Reminder.OfRoutine("morning")))
            assertTrue(model.state.value.lock.isLocked)
            assertTrue(lock.hidesRecents)
            model.onEvent(AppEvent.Shown)
            assertFalse(model.state.value.lock.isLocked)
            assertEquals(expected = AppLink.Reminder.OfRoutine("morning"), actual = model.state.value.link)
            model.onEvent(AppEvent.Hidden)
            assertTrue(model.state.value.lock.isLocked)
        }
    }

    @Test
    fun `no state on the way shows Home without the lock`() = runTest(dispatcher) {
        onPhone(this) { store ->
            val model = AppViewModel(store, AppLock(store, FakeAuthenticator()))
            val seen = mutableListOf<AppUiState>()
            model.state.onEach { seen += it }.launchIn(backgroundScope)

            val home = seen.filter { it.screenMode == AppScreenMode.Home }

            assertTrue(home.isNotEmpty())
            assertTrue(home.all { it.lock.isLocked && it.lock.hidesRecents })
        }
    }

    @Test
    fun `coming to the front asks, and leaving locks at once`() = runTest(dispatcher) {
        onPhone(this) { store ->
            val window = FakeAuthenticator(AuthOutcome.SUCCESS, AuthOutcome.CANCELLED)
            val model = AppViewModel(store, AppLock(store, window))

            model.onEvent(AppEvent.Shown)
            assertFalse(model.state.value.lock.isLocked)

            model.onEvent(AppEvent.Hidden)
            assertTrue(model.state.value.lock.isLocked)

            model.onEvent(AppEvent.Shown)
            model.onEvent(AppEvent.Unlock)
            assertEquals(
                expected = listOf(AuthReason.UNLOCK, AuthReason.UNLOCK, AuthReason.UNLOCK),
                actual = window.questions,
            )
        }
    }

    @Test
    fun `a tapped reminder is kept until it was followed, and a second one takes its place`() = runTest(dispatcher) {
        onPhone(this) { store ->
            val model = AppViewModel(store, AppLock(store, FakeAuthenticator()))

            model.onEvent(AppEvent.LinkOpened(AppLink.Reminder.OfRoutine("morning")))
            model.onEvent(AppEvent.LinkOpened(AppLink.Reminder.OfHabit(store.habitId())))

            assertEquals(expected = AppLink.Reminder.OfHabit(store.habitId()), actual = model.state.value.link)
            assertEquals(expected = store.habitId(), actual = model.state.value.linkHabit)

            model.onEvent(AppEvent.LinkFollowed)
            assertNull(model.state.value.link)
            assertNull(model.state.value.linkHabit)
        }
    }

    @Test
    fun `an archived habit still has a page, and a deleted one hasn't`() = runTest(dispatcher) {
        onPhone(this, lockOn = false) { store ->
            val model = AppViewModel(store, AppLock(store, FakeAuthenticator()))
            val id = store.habitId()
            val habit = (store.state.value as StoreState.Ready).snapshot.habits.single().id

            store.habits.archive(habit, TODAY)
            model.onEvent(AppEvent.LinkOpened(AppLink.Reminder.OfHabit(id)))
            assertEquals(expected = id, actual = model.state.value.linkHabit)

            store.habits.delete(habit)
            assertNull(model.state.value.linkHabit)
            assertEquals(expected = AppLink.Reminder.OfHabit(id), actual = model.state.value.link)
        }
    }

    @Test
    fun `on Welcome a tapped reminder is dropped`() = runTest(dispatcher) {
        TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
            val model = AppViewModel(temp.store, AppLock(temp.store, FakeAuthenticator()))
            // Tapped while the phone's data is still opening.
            model.onEvent(AppEvent.LinkOpened(AppLink.Reminder.OfHabit("7f3a")))

            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }

            assertEquals(expected = AppScreenMode.Welcome, actual = model.state.value.screenMode)
            assertNull(model.state.value.link)
        }
    }
}
