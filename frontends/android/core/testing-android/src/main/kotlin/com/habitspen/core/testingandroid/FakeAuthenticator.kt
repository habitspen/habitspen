package com.habitspen.core.testingandroid

import com.habitspen.core.security.AuthOutcome
import com.habitspen.core.security.AuthReason
import com.habitspen.core.security.Authenticator
import kotlinx.coroutines.CompletableDeferred

/**
 * Stands in for Android's fingerprint window. Each question gets the next of [outcomes]; with none
 * left it stays open until [answer] is called, as a window nobody has answered yet.
 */
public class FakeAuthenticator(vararg outcomes: AuthOutcome) : Authenticator {
    private val next = ArrayDeque(outcomes.toList())
    private val asked = mutableListOf<AuthReason>()
    private var open: CompletableDeferred<AuthOutcome>? = null

    /** Whether the phone has a screen lock. */
    public var isSetUp: Boolean = true

    /** Every question so far, in order. */
    public val questions: List<AuthReason>
        get() = asked.toList()

    override fun isAvailable(): Boolean = isSetUp

    override suspend fun authenticate(reason: AuthReason): AuthOutcome {
        asked += reason
        next.removeFirstOrNull()?.let { return it }
        val window = CompletableDeferred<AuthOutcome>()
        open = window
        return window.await()
    }

    /** Answers the question that is open. */
    public fun answer(outcome: AuthOutcome) {
        val window = checkNotNull(open) { "No question is open" }
        open = null
        window.complete(outcome)
    }
}
