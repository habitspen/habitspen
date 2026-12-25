package com.habitspen.core.security

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** What the screen needs to know about the lock at one moment. */
public data class LockState(
    /** True while the lock page covers the app. */
    val isLocked: Boolean = false,
    /** True while the lock is on, so the app's picture is kept out of the recent apps. */
    val hidesRecents: Boolean = false,
    /** True while Android's question is open. */
    val isAsking: Boolean = false,
    /** Why the last try didn't work, if it didn't. */
    val problem: LockProblem? = null,
)

/**
 * App Lock (stage-d.md §4). One fact is remembered, whether the app was opened since it was last
 * hidden; everything else is worked out from it and from the setting:
 *
 * > locked = the lock is on **and** the person is in the app **and** not opened
 *
 * So the first picture after a start already knows it. All calls come from the main thread, and it
 * lives as long as the process: a turned phone changes nothing about it.
 */
public class AppLock(private val store: HabitStore, private val authenticator: Authenticator) {

    private data class Facts(
        val opened: Boolean = false,
        val asking: AuthReason? = null,
        val problem: LockProblem? = null,
    )

    private val facts = MutableStateFlow(Facts())

    // The question is asked once by itself: at a start, and after each time the app was left.
    private var isQuestionDue = true
    private var isInFront = false

    /** The lock as it is, following the store and every question. */
    public val state: Flow<LockState> = combine(store.state, facts) { stored, _ -> stateFor(stored) }
        .distinctUntilChanged()

    /** The lock for [stored], at once: what is drawn from a picture of the store can't lag behind it. */
    public fun stateFor(stored: StoreState): LockState {
        val now = facts.value
        val isOn = isOn(stored)
        return LockState(
            isLocked = isOn && !now.opened,
            hidesRecents = isOn,
            isAsking = now.asking != null,
            problem = now.problem,
        )
    }

    /** Whether the app's picture is kept out of the recent apps; read in `onPause`. */
    public val hidesRecents: Boolean
        get() = isOn(store.state.value)

    /**
     * Somebody is typing an account's password: what follows is theirs, and Android's question doesn't
     * come on top of it, however the account's App Lock is set.
     */
    public fun onLogInStarted() {
        isQuestionDue = false
        facts.update { it.copy(opened = true, problem = null) }
    }

    /** The app is no longer on the screen. Not for a turned phone, which only swaps the activity. */
    public fun onHidden() {
        isInFront = false
        when (facts.value.asking) {
            // Older phones ask for the PIN on a screen of their own, which hides the app.
            AuthReason.UNLOCK, AuthReason.TURN_ON -> return

            // Leaving in the middle of turning it off gets nobody round the lock.
            AuthReason.TURN_OFF, null -> Unit
        }
        facts.update { it.copy(opened = false, problem = null) }
        val stored = store.state.value
        isQuestionDue = stored !is StoreState.Ready || stateFor(stored).isLocked
    }

    /** The app is in front. Asks, if a question is due and the app is locked. */
    public suspend fun onShown() {
        isInFront = true
        if (!isQuestionDue) return
        store.state.first { it is StoreState.Ready }
        if (!isInFront || !isQuestionDue || facts.value.asking != null) return
        isQuestionDue = false
        unlock()
    }

    /** Asks the owner to open the app. Does nothing while a question is open. */
    public suspend fun unlock() {
        if (!stateFor(store.state.value).isLocked) return
        val outcome = ask(AuthReason.UNLOCK) ?: return
        facts.update {
            if (outcome == AuthOutcome.SUCCESS) {
                it.copy(opened = true, problem = null)
            } else {
                it.copy(problem = problemOf(outcome))
            }
        }
    }

    /**
     * Turns the lock on or off, after the owner confirms. Returns why it didn't work; closing the
     * window says nothing.
     */
    public suspend fun setEnabled(on: Boolean): LockProblem? {
        val stored = store.state.value as? StoreState.Ready ?: return null
        if (facts.value.asking != null || stored.snapshot.meta.appLockEnabled == on) return null
        if (on && !authenticator.isAvailable()) return LockProblem.NOT_SET_UP
        val outcome = ask(if (on) AuthReason.TURN_ON else AuthReason.TURN_OFF) ?: return null
        if (outcome != AuthOutcome.SUCCESS) return problemOf(outcome)
        // Opened first, or turning it on would lock the app in front of the person.
        facts.update { it.copy(opened = true, problem = null) }
        return when (store.settings.set(DeviceSetting.AppLock(on))) {
            is WriteResult.Saved, WriteResult.Gone -> null
            is WriteResult.Refused, is WriteResult.Failed -> LockProblem.FAILED
        }
    }

    /** One question at a time: null when another one is already open. */
    private suspend fun ask(reason: AuthReason): AuthOutcome? {
        if (facts.value.asking != null) return null
        facts.update { it.copy(asking = reason) }
        return try {
            authenticator.authenticate(reason)
        } finally {
            facts.update { it.copy(asking = null) }
        }
    }

    private fun isOn(stored: StoreState): Boolean {
        val meta = (stored as? StoreState.Ready)?.snapshot?.meta ?: return false
        return meta.appLockEnabled && meta.mode != Mode.SIGNED_OUT
    }

    private fun problemOf(outcome: AuthOutcome): LockProblem? = when (outcome) {
        AuthOutcome.SUCCESS, AuthOutcome.CANCELLED -> null
        AuthOutcome.NOT_SET_UP -> LockProblem.NOT_SET_UP
        AuthOutcome.LOCKED_OUT -> LockProblem.LOCKED_OUT
        AuthOutcome.FAILED -> LockProblem.FAILED
    }
}
