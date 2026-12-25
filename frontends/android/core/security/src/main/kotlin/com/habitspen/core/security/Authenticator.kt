package com.habitspen.core.security

import androidx.annotation.StringRes

/** How one question to the phone's owner ended. */
public enum class AuthOutcome {
    /** The owner proved who they are. */
    SUCCESS,

    /** The window was closed, or Android interrupted it. */
    CANCELLED,

    /** The phone has no screen lock (PIN, pattern or password). */
    NOT_SET_UP,

    /** Too many failed tries: Android blocks them for a while. */
    LOCKED_OUT,

    /** Anything else went wrong. */
    FAILED,
}

/** What the owner is asked to confirm, with the words Android's window shows for it. */
public enum class AuthReason(
    /** The line in Android's window. */
    @StringRes public val text: Int,
) {
    /** Open the locked app. */
    UNLOCK(R.string.security_reason_unlock),

    /** Turn the lock on. */
    TURN_ON(R.string.security_reason_turn_on),

    /** Turn the lock off. */
    TURN_OFF(R.string.security_reason_turn_off),
}

/** Why a question didn't work, in words for the person. A closed window has none. */
public enum class LockProblem(
    /** The sentence shown. */
    @StringRes public val text: Int,
) {
    /** The phone has no screen lock. */
    NOT_SET_UP(R.string.security_problem_not_set_up),

    /** Android blocks more tries for now. */
    LOCKED_OUT(R.string.security_problem_locked_out),

    /** Something else. */
    FAILED(R.string.security_problem_failed),
}

/**
 * Asks the phone to confirm that its owner holds it: fingerprint or face, with the phone's own PIN,
 * pattern or password as the way round. A seam, because it needs a person (02b §5).
 */
public interface Authenticator {
    /** Whether this phone can confirm its owner at all. */
    public fun isAvailable(): Boolean

    /** Asks once, and waits for the answer. */
    public suspend fun authenticate(reason: AuthReason): AuthOutcome
}
