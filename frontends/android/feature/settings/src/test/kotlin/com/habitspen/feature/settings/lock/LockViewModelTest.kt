package com.habitspen.feature.settings.lock

import com.habitspen.core.security.AppLock
import com.habitspen.core.security.AuthOutcome
import com.habitspen.core.security.AuthReason
import com.habitspen.core.security.LockProblem
import com.habitspen.core.testingandroid.FakeAuthenticator
import com.habitspen.feature.settings.data.onGuestPhone
import kotlinx.coroutines.flow.first
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** The switch for App Lock moves only after the owner said yes (ST-05). */
class LockViewModelTest {

    @Test
    fun `the switch moves after the owner confirms, and not before`() = onGuestPhone {
        val window = FakeAuthenticator()
        val model = LockViewModel(store, AppLock(store, window))

        model.onEvent(LockEvent.Turn(true))
        val asking = model.state.first { it.isAsking }
        assertFalse(asking.isOn)
        window.answer(AuthOutcome.SUCCESS)

        model.state.first { it.isOn && !it.isAsking }
        assertEquals(expected = listOf(AuthReason.TURN_ON), actual = window.questions)
        assertEquals(expected = true, actual = snapshot.meta.appLockEnabled)
    }

    @Test
    fun `a failed try is told once, and the switch stays`() = onGuestPhone {
        val model = LockViewModel(store, AppLock(store, FakeAuthenticator(AuthOutcome.LOCKED_OUT)))

        model.onEvent(LockEvent.Turn(true))
        val told = model.state.first { it.problem != null }

        assertEquals(expected = LockProblem.LOCKED_OUT, actual = told.problem)
        assertFalse(told.isOn)

        model.onEvent(LockEvent.ProblemShown)
        model.state.first { it.problem == null }
    }

    @Test
    fun `turning it off asks too`() = onGuestPhone {
        val window = FakeAuthenticator(AuthOutcome.SUCCESS, AuthOutcome.SUCCESS)
        val model = LockViewModel(store, AppLock(store, window))
        model.onEvent(LockEvent.Turn(true))
        model.state.first { it.isOn }

        model.onEvent(LockEvent.Turn(false))
        model.state.first { !it.isOn }

        assertEquals(expected = listOf(AuthReason.TURN_ON, AuthReason.TURN_OFF), actual = window.questions)
    }
}
