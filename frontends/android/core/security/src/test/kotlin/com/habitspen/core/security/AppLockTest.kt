package com.habitspen.core.security

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testingandroid.FakeAuthenticator
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A guest's phone with a stand-in for Android's window; `lockOn` says how the last run left it. */
private class Phone(val scope: TestScope, val store: HabitStore, val window: FakeAuthenticator) {
    val lock = AppLock(store, window)

    /** The lock as the screen sees it now. */
    val now: LockState
        get() = lock.stateFor(store.state.value)

    val isOn: Boolean
        get() = (store.state.value as StoreState.Ready).snapshot.meta.appLockEnabled

    /** Starts [block] and lets it run until it waits for the window's answer, which may never come. */
    fun asking(block: suspend () -> Unit) =
        scope.backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { block() }
}

/** App Lock: when the app is locked, when it asks, and what each answer does (stage-d.md §4). */
// Reason: the tests run coroutines on the test dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
class AppLockTest {

    private val clock = MutableClock(date = LocalDate.of(2026, 12, 25), time = LocalTime.NOON)

    private suspend fun onPhone(
        test: TestScope,
        vararg answers: AuthOutcome,
        lockOn: Boolean = true,
        guest: Boolean = true,
        body: suspend Phone.() -> Unit,
    ) {
        TempHabitStore.create(clock = clock, dispatcher = UnconfinedTestDispatcher(test.testScheduler)).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            if (guest) temp.store.startGuest()
            if (lockOn) temp.store.settings.set(DeviceSetting.AppLock(true))
            Phone(test, temp.store, FakeAuthenticator(*answers)).body()
        }
    }

    @Test
    fun `a start with the lock on is locked from the first picture`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this) {
            assertTrue(now.isLocked)
            assertTrue(now.hidesRecents)
            assertTrue(lock.hidesRecents)
            assertTrue(lock.state.first().isLocked)
            assertEquals(expected = emptyList(), actual = window.questions)
        }
    }

    @Test
    fun `with the lock off nothing is locked or asked`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, lockOn = false) {
            lock.onShown()

            assertFalse(now.isLocked)
            assertFalse(lock.hidesRecents)
            assertEquals(expected = emptyList(), actual = window.questions)
        }
    }

    @Test
    fun `on Welcome nothing is locked`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, guest = false) {
            lock.onShown()

            assertFalse(now.isLocked)
            assertFalse(lock.hidesRecents)
            assertEquals(expected = emptyList(), actual = window.questions)
        }
    }

    @Test
    fun `it asks once when the app is in front, and the right answer opens it`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.SUCCESS) {
            lock.onShown()
            lock.onShown()

            assertFalse(now.isLocked)
            assertEquals(expected = listOf(AuthReason.UNLOCK), actual = window.questions)
        }
    }

    @Test
    fun `after closing the window only the button asks again`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.CANCELLED, AuthOutcome.SUCCESS) {
            lock.onShown()
            lock.onShown()

            assertTrue(now.isLocked)
            assertNull(now.problem)
            assertEquals(expected = 1, actual = window.questions.size)

            lock.unlock()

            assertFalse(now.isLocked)
        }
    }

    @Test
    fun `each way it fails is said, and leaving forgets it`() = runTest(UnconfinedTestDispatcher()) {
        val said = mapOf(
            AuthOutcome.NOT_SET_UP to LockProblem.NOT_SET_UP,
            AuthOutcome.LOCKED_OUT to LockProblem.LOCKED_OUT,
            AuthOutcome.FAILED to LockProblem.FAILED,
        )
        for ((outcome, problem) in said) {
            onPhone(this, outcome) {
                lock.onShown()

                assertTrue(now.isLocked)
                assertEquals(expected = problem, actual = now.problem)

                lock.onHidden()
                assertNull(now.problem)
            }
        }
    }

    @Test
    fun `leaving the app locks it, and coming back asks again`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.SUCCESS, AuthOutcome.CANCELLED) {
            lock.onShown()
            lock.onHidden()

            assertTrue(now.isLocked)

            lock.onShown()

            assertEquals(expected = listOf(AuthReason.UNLOCK, AuthReason.UNLOCK), actual = window.questions)
        }
    }

    @Test
    fun `a PIN screen of its own hides the app without starting over`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this) {
            asking { lock.onShown() }

            lock.onHidden()
            lock.onShown()
            assertTrue(now.isAsking)
            window.answer(AuthOutcome.SUCCESS)

            assertFalse(now.isLocked)
            assertFalse(now.isAsking)
            assertEquals(expected = 1, actual = window.questions.size)
        }
    }

    @Test
    fun `turning it on writes it and leaves the app open`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.SUCCESS, lockOn = false) {
            assertNull(lock.setEnabled(true))

            assertTrue(isOn)
            assertFalse(now.isLocked)
            assertTrue(now.hidesRecents)
            assertEquals(expected = listOf(AuthReason.TURN_ON), actual = window.questions)
        }
    }

    @Test
    fun `leaving while turning it on doesn't lock the app in front of the person`() = runTest(
        UnconfinedTestDispatcher(),
    ) {
        onPhone(this, lockOn = false) {
            asking { lock.setEnabled(true) }

            lock.onHidden()
            window.answer(AuthOutcome.SUCCESS)

            assertTrue(isOn)
            assertFalse(now.isLocked)
        }
    }

    @Test
    fun `turning it off asks first`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.SUCCESS, AuthOutcome.SUCCESS) {
            lock.onShown()

            assertNull(lock.setEnabled(false))

            assertFalse(isOn)
            assertFalse(lock.hidesRecents)
            assertEquals(expected = AuthReason.TURN_OFF, actual = window.questions.last())
        }
    }

    @Test
    fun `leaving while turning it off locks the app`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.SUCCESS) {
            lock.onShown()
            asking { lock.setEnabled(false) }

            lock.onHidden()

            assertTrue(now.isLocked)
            assertTrue(isOn)
        }
    }

    @Test
    fun `a no or a closed window leaves the switch where it is`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, AuthOutcome.CANCELLED, AuthOutcome.FAILED, lockOn = false) {
            assertNull(lock.setEnabled(true))
            assertEquals(expected = LockProblem.FAILED, actual = lock.setEnabled(true))

            assertFalse(isOn)
        }
    }

    @Test
    fun `without a screen lock it can't be turned on, and no window opens`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this, lockOn = false) {
            window.isSetUp = false

            assertEquals(expected = LockProblem.NOT_SET_UP, actual = lock.setEnabled(true))

            assertFalse(isOn)
            assertEquals(expected = emptyList(), actual = window.questions)
        }
    }

    @Test
    fun `asking for what is already so asks nothing`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this) {
            assertNull(lock.setEnabled(true))

            assertEquals(expected = emptyList(), actual = window.questions)
        }
    }

    @Test
    fun `one question at a time`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this) {
            asking { lock.onShown() }

            lock.unlock()
            assertNull(lock.setEnabled(false))

            assertEquals(expected = 1, actual = window.questions.size)
        }
    }

    @Test
    fun `a window that never answers holds nothing back once it is dropped`() = runTest(UnconfinedTestDispatcher()) {
        onPhone(this) {
            val waiting = asking { lock.onShown() }
            assertTrue(now.isAsking)

            waiting.cancel()

            assertFalse(now.isAsking)
            assertTrue(now.isLocked)
        }
    }

    @Test
    fun `a question waits for the phone's data, and none comes if the app left meanwhile`() =
        runTest(UnconfinedTestDispatcher()) {
            val writer = UnconfinedTestDispatcher(testScheduler)
            TempHabitStore.create(clock = clock, dispatcher = writer).use { temp ->
                val window = FakeAuthenticator()
                val lock = AppLock(temp.store, window)
                val waiting = launch(start = CoroutineStart.UNDISPATCHED) { lock.onShown() }

                lock.onHidden()
                temp.store.open()
                waiting.join()

                assertEquals(expected = emptyList(), actual = window.questions)
            }
        }
}
