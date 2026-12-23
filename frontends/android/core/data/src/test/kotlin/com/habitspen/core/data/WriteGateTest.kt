package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import java.util.Random
import kotlin.test.Test

/**
 * Stress-tests [HabitStore]'s write gate across 1,000 seeded operations with cancellations
 * (04c §4.5, stage-a.md §3 A6). Parity: SY-01.
 */
public class WriteGateTest {

    @Test
    public fun `1000 seeded operations with cancellations leave snapshot equal to freshly opened file`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val clock = testClock(today)

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                store.startGuest()
                val habits = ArrayList<Habit>()
                repeat(4) { i ->
                    val kind = HabitKind.entries[i % 3]
                    habits.add(store.addTestHabit("Seed $i", kind = kind, startDate = today.minusDays(30)))
                }
                val run = SeededRun(
                    scope = this,
                    store = store,
                    habits = habits,
                    today = today,
                    rng = Random(42L),
                    dispatcher = dispatcher,
                )

                repeat(1_000) { step ->
                    run.step(step)
                    if (step % 25 == 0) {
                        advanceUntilIdle()
                    }
                }
                advanceUntilIdle()
                assertLiveEqualsReopened(temp.file, dispatcher, clock, today, store)
            } finally {
                store.close()
            }
        }
    }

    private suspend fun assertLiveEqualsReopened(
        dbFile: java.io.File,
        dispatcher: CoroutineDispatcher,
        clock: com.habitspen.core.testing.MutableClock,
        today: LocalDate,
        store: HabitStore,
    ) {
        val live = store.requireSnapshot()
        val freshDb = HabitsDb(file = dbFile, io = dispatcher, freeBytes = { Long.MAX_VALUE })
        val freshStore = openStore(db = freshDb, writer = dispatcher, clock = clock)
        try {
            val fresh = freshStore.requireSnapshot()
            assertEquals(fresh.habits, live.habits)
            assertEquals(fresh.logs, live.logs)
            assertEquals(fresh.meta, live.meta)
            assertEquals(fresh.dayView(today), live.dayView(today))
            assertEquals(fresh.habitStats(today), live.habitStats(today))
        } finally {
            freshStore.close()
            freshDb.close()
        }
    }
}

private class SeededRun(
    private val scope: TestScope,
    private val store: HabitStore,
    private val habits: MutableList<Habit>,
    private val today: LocalDate,
    private val rng: Random,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun step(index: Int) {
        val roll = rng.nextInt(100)
        when {
            roll < 45 -> launchTick()
            roll < 65 -> launchClear()
            roll < 75 -> launchAdd(index)
            roll < 90 -> launchSyncEntry(index)
            roll < 98 -> store.trimMemory()
            else -> runWipeAndReopenGuest(index)
        }
    }

    private fun launchTick() {
        val h = habits.firstOrNull() ?: return
        val picked = habits[rng.nextInt(habits.size)]
        val day = today.minusDays(rng.nextInt(15).toLong())
        val job = scope.launch(dispatcher) { store.logEntry(picked.id, day, rng.nextInt(101)) }
        if (rng.nextInt(6) == 0 && h.id != picked.id) job.cancel()
    }

    private fun launchClear() {
        if (habits.isEmpty()) return
        val h = habits[rng.nextInt(habits.size)]
        val day = today.minusDays(rng.nextInt(15).toLong())
        val job = scope.launch(dispatcher) { store.clearEntry(h.id, day) }
        if (rng.nextInt(6) == 0) job.cancel()
    }

    private fun launchAdd(index: Int) {
        if (habits.size >= 20) return
        val job = scope.launch(dispatcher) {
            val newHabit = NewHabit("Dyn $index", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today.minusDays(10))
            val added = store.habits.add(newHabit)
            if (added is WriteResult.Saved) {
                habits.add(added.value)
            }
        }
        if (rng.nextInt(6) == 0) job.cancel()
    }

    private fun launchSyncEntry(index: Int) {
        if (habits.isEmpty()) return
        val h = habits[rng.nextInt(habits.size)]
        val day = today.minusDays(rng.nextInt(15).toLong())
        val job = scope.launch(dispatcher) {
            store.applyTurn {
                entries.put(Entry(h.id, day, value = 100, updatedAt = index.toLong() + 1L), dirty = false)
            }
        }
        if (rng.nextInt(6) == 0) job.cancel()
    }

    private suspend fun runWipeAndReopenGuest(index: Int) {
        scope.advanceUntilIdle()
        if (store.requireSnapshot().meta.mode == Mode.GUEST) {
            store.wipe(WipeReason.DELETE_GUEST_DATA)
            habits.clear()
            store.startGuest()
            habits.add(store.addTestHabit("Rebuilt $index", startDate = today.minusDays(10)))
        }
    }
}
