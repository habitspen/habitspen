package com.habitspen.feature.settings

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.testing.FakeAccount
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testing.access
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.LocalDate
import java.time.LocalTime
import kotlin.time.Duration.Companion.seconds

internal const val EMAIL: String = "sam@example.com"
internal const val PASSWORD: String = "right"

private val A_MOMENT = 2.seconds

/** A phone signed in to an account on a server in memory. */
internal class AccountPhone(
    val store: HabitStore,
    val server: FakeServer,
    val scope: TestScope,
    val io: CoroutineDispatcher,
    val clock: MutableClock,
) {
    val account: FakeAccount
        get() = server.account(EMAIL)

    val snapshot: Snapshot
        get() = (store.state.value as StoreState.Ready).snapshot

    /**
     * Lets what was started come to an end. The server answers in the background, which only moving
     * the clock forward lets run.
     */
    // Reason: advanceTimeBy and runCurrent are the test library's way to drive the main dispatcher.
    @OptIn(ExperimentalCoroutinesApi::class)
    fun settle() {
        scope.advanceTimeBy(A_MOMENT)
        scope.runCurrent()
    }

    private val watched = mutableListOf<SharedFlow<*>>()

    /**
     * Keeps a state that is only made while somebody looks. The one who looks lives in the test's
     * background, which [onAccountPhone]'s `runTest` ends with the test.
     */
    fun <T> watch(state: StateFlow<T>): StateFlow<T> {
        watched += state.shareIn(scope.backgroundScope, SharingStarted.Eagerly)
        settle()
        return state
    }
}

/** Logs the phone in, as a person does on the sign-in screen. */
internal suspend fun AccountPhone.logIn() {
    store.account.logIn(server = server.address, email = EMAIL, password = PASSWORD)
    settle()
}

/** Runs [body] on a phone that [signIn] has brought to where the test starts. */
// Reason: setMain and advanceUntilIdle are the test library's way to drive the main dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
internal fun onAccountPhone(
    signIn: suspend AccountPhone.() -> Unit = { logIn() },
    body: suspend AccountPhone.() -> Unit,
) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            val clock = MutableClock(date = LocalDate.of(2026, 12, 25), time = LocalTime.NOON)
            val server = FakeServer(backgroundScope, clock)
            server.addAccount(EMAIL, password = PASSWORD).name = "Sam"
            TempHabitStore.create(
                clock = clock,
                dispatcher = dispatcher,
                server = server.access(dispatcher),
            ).use { temp ->
                temp.store.open()
                temp.store.state.first { it is StoreState.Ready }
                val phone = AccountPhone(temp.store, server, this, dispatcher, clock)
                phone.signIn()
                phone.body()
            }
        }
    } finally {
        Dispatchers.resetMain()
    }
}
