package com.habitspen.feature.settings.data

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDate
import java.time.LocalTime

internal val TODAY: LocalDate = LocalDate.of(2026, 12, 23)

/** A storage app that can be told to misbehave. */
internal class FakeDocuments {
    private val stored = mutableMapOf<String, ByteArray>()
    private val removed = mutableListOf<String>()

    /** What the storage app holds, by address. */
    val files: Map<String, ByteArray> get() = stored

    /** The addresses that were deleted. */
    val deleted: List<String> get() = removed

    /** How many bytes of the end it loses without saying so. */
    var dropsBytes = 0
    var isUnreadable = false
    var isFull = false
    var refusesWriting = false

    val documents = Documents(
        openOut = ::openOut,
        openIn = { uri ->
            if (isUnreadable) throw IOException("The provider failed")
            stored[uri]?.inputStream()
        },
        sizeOf = { uri -> stored[uri]?.size?.toLong() },
        remove = { uri ->
            removed += uri
            stored.remove(uri)
        },
    )

    /** A file that was already there, holding [words]. */
    fun hold(uri: String, words: String) {
        stored[uri] = words.encodeToByteArray()
    }

    private fun openOut(uri: String): OutputStream {
        if (refusesWriting) throw SecurityException("Not allowed")
        if (isFull) {
            return object : OutputStream() {
                override fun write(byte: Int): Unit = throw IOException("No space left on device")
            }
        }
        return object : ByteArrayOutputStream() {
            override fun close() {
                stored[uri] = toByteArray().let { it.copyOf(it.size - dropsBytes) }
            }
        }
    }
}

/** A guest's phone with a store on disk and a storage app of its own. */
internal class GuestPhone(val store: HabitStore, val scope: TestScope, val io: CoroutineDispatcher) {
    val storage = FakeDocuments()

    val snapshot: Snapshot
        get() = (store.state.value as StoreState.Ready).snapshot

    val habitNames: List<String>
        get() = snapshot.habits.map { it.name }

    suspend fun addHabit(name: String) {
        store.habits.add(
            NewHabit(name = name, kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY),
        )
    }
}

// Reason: setMain and advanceUntilIdle are the test library's way to drive the main dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
internal fun onGuestPhone(body: suspend GuestPhone.() -> Unit) {
    val dispatcher = StandardTestDispatcher()
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            withGuestPhone(this, dispatcher, body)
        }
    } finally {
        Dispatchers.resetMain()
    }
}

/** Runs [body] on a guest's phone in a test that runs already, with its [scope] and [dispatcher]. */
internal suspend fun withGuestPhone(
    scope: TestScope,
    dispatcher: CoroutineDispatcher,
    body: suspend GuestPhone.() -> Unit,
) {
    val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
        temp.store.open()
        temp.store.state.first { it is StoreState.Ready }
        temp.store.startGuest()
        GuestPhone(temp.store, scope, dispatcher).body()
    }
}

/** The Data page's state holder on this phone, with its storage app. */
internal fun GuestPhone.dataViewModel(): DataViewModel = DataViewModel(
    store = store,
    documents = storage.documents,
    clock = MutableClock(date = TODAY, time = LocalTime.NOON),
    io = io,
)

/** Taps a button, lets the window open, and picks [uri] in it. */
internal fun DataViewModel.pick(action: DataAction, uri: String?) {
    onEvent(DataEvent.Start(action))
    onEvent(DataEvent.PickerShown)
    onEvent(DataEvent.Picked(uri))
}
