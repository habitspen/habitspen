package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.SyncKey
import com.habitspen.core.database.SyncState
import com.habitspen.core.database.unsent
import com.habitspen.core.model.Habit
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.SegmentWire
import com.habitspen.core.testing.FakeAccount
import com.habitspen.core.testing.FakeServer
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal const val EMAIL: String = "sam@example.com"

/** Longer than a change waits before it goes up, shorter than the minute between rounds. */
private val A_MOMENT = 2.seconds

/** A server in memory, and phones that talk to it, all in virtual time. */
internal class SyncWorld(val scope: TestScope) : AutoCloseable {
    val clock: MutableClock = testClock()
    val server: FakeServer = FakeServer(scope.backgroundScope, clock)
    private val io: CoroutineDispatcher = StandardTestDispatcher(scope.testScheduler)
    private val phones = ArrayList<Phone>()

    val account: FakeAccount
        get() = server.account(EMAIL)

    /** A phone with an empty app, open and in front. */
    suspend fun phone(hooks: StoreStepHooks = StoreStepHooks(), sessions: SessionStore = MemorySessionStore()): Phone {
        val temp = TempHabitsDb.create(io = io)
        return Phone(temp = temp, sessions = sessions, hooks = hooks, db = temp.db).also {
            phones.add(it)
            it.open()
        }
    }

    /** A phone that is signed in to a new account and has finished its first round. */
    suspend fun signedInPhone(): Phone {
        if (EMAIL !in server.accounts) server.addAccount(EMAIL)
        return phone().also {
            it.logIn()
            moment()
        }
    }

    /** Lets what was started come to an end. */
    fun moment(time: Duration = A_MOMENT) {
        scope.advanceTimeBy(time)
        scope.runCurrent()
    }

    override fun close() {
        phones.forEach { it.close() }
    }

    inner class Phone(
        private val temp: TempHabitsDb,
        val sessions: SessionStore,
        private var hooks: StoreStepHooks,
        private var db: HabitsDb,
    ) : AutoCloseable {
        var store: HabitStore = make()
            private set

        val snapshot: Snapshot
            get() = store.requireSnapshot()

        val status: SyncStatus
            get() = store.sync.status.value

        suspend fun open() {
            store.open()
            store.state.first { it !is StoreState.Opening }
            store.sync.appOpened()
            scope.runCurrent()
        }

        /** Android ends the app, and the person opens it again. */
        suspend fun restart(isOpened: Boolean = true, hooks: StoreStepHooks = StoreStepHooks()) {
            store.close()
            this.hooks = hooks
            db = temp.reopen(ioDispatcher = io)
            store = make()
            if (isOpened) {
                open()
            } else {
                store.open()
                store.state.first { it !is StoreState.Opening }
            }
        }

        suspend fun logIn(email: String = EMAIL, password: String = "right"): LogInResult =
            store.account.logIn(server = server.address, email = email, password = password)

        suspend fun meta(key: MetaKey): String? = db.readOnReader { meta(key) }

        suspend fun waiting(): Int = db.readOnReader { unsent.count() }

        suspend fun state(key: SyncKey): SyncState? {
            var state: SyncState? = null
            store.applyTurn { state = sync.stateOf(key) }
            return state
        }

        override fun close() {
            store.close()
            db.close()
            temp.close()
        }

        private fun make(): HabitStore = HabitStore(
            db = db,
            clock = clock,
            writer = io,
            figureBudgetBytes = DEFAULT_TEST_BUDGET_BYTES,
            backupFiles = testBackupFiles(io),
            server = ServerAccess(api = server.api(io), sessions = sessions),
            inside = StoreInside(hooks = StoreHooks(steps = hooks)),
        )
    }
}

internal fun syncTest(block: suspend SyncWorld.() -> Unit): Unit = runTest {
    SyncWorld(this).use { it.block() }
}

/** What the phone shows is what its file holds. */
internal suspend fun SyncWorld.Phone.assertShowsItsFile() {
    val shown = snapshot
    store.applyTurn { markReload() }
    val fresh = snapshot
    assertEquals(expected = fresh.habits, actual = shown.habits)
    assertEquals(expected = fresh.logs, actual = shown.logs)
    assertEquals(expected = fresh.routines, actual = shown.routines)
    assertEquals(expected = fresh.groups, actual = shown.groups)
    assertEquals(expected = fresh.journals, actual = shown.journals)
}

internal suspend fun SyncWorld.Phone.addHabit(name: String): Habit =
    store.addTestHabit(name, startDate = LocalDate.of(2026, 6, 1))

internal fun uuid(number: Int): String = "00000000-0000-4000-8000-" + "$number".padStart(length = 12, padChar = '0')

internal fun habitWire(id: String, name: String, at: Long, deleted: Boolean = false): HabitWire = HabitWire(
    id = id,
    name = name,
    kind = "check",
    schedule = listOf(SegmentWire(start = "2026-06-01", weekdays = 127)),
    startDate = "2026-06-01",
    updatedAt = at,
    deleted = deleted,
)

internal fun entryWire(habit: String, day: String, value: Int, at: Long): EntryWire =
    EntryWire(habitId = habit, day = day, value = value, updatedAt = at)

internal fun routineWire(id: String, name: String, at: Long): CategoryWire =
    CategoryWire(id = id, name = name, updatedAt = at)

internal fun groupWire(id: String, name: String, at: Long): GroupWire = GroupWire(id = id, name = name, updatedAt = at)
