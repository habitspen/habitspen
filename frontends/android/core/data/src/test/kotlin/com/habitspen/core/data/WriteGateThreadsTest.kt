package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.model.HabitKind
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import java.util.concurrent.Executors
import kotlin.test.Test

/**
 * Drives 2,000 concurrent ticks from four real OS threads against a single [HabitStore] and
 * verifies the reopened `habits.db` matches the live snapshot (stage-a.md §3 A6, §4). Parity: SY-01.
 */
public class WriteGateThreadsTest {

    @Test
    public fun `2000 ticks from four real threads leave reopened file equal to snapshot`() = runTest {
        val today = LocalDate.of(2026, 6, 30)
        val clock = testClock(today)
        val workerPool = Executors.newFixedThreadPool(4)
        val writerPool = Executors.newSingleThreadExecutor()
        val ioPool = Executors.newSingleThreadExecutor()
        val workerDispatcher = workerPool.asCoroutineDispatcher()
        val writerDispatcher = writerPool.asCoroutineDispatcher()
        val ioDispatcher = ioPool.asCoroutineDispatcher()

        try {
            TempHabitsDb.create(io = ioDispatcher).use { temp ->
                val store = openStore(db = temp.db, writer = writerDispatcher, clock = clock)
                try {
                    val habits = List(4) { i ->
                        store.addTestHabit(
                            "ThreadHabit $i",
                            kind = HabitKind.PERCENT,
                            startDate = today.minusDays(20),
                        )
                    }
                    coroutineScope {
                        val jobs = List(4) { threadIndex ->
                            async(workerDispatcher) {
                                val habit = habits[threadIndex]
                                for (i in 0 until 500) {
                                    val day = today.minusDays((i % 20).toLong())
                                    store.logEntry(habit.id, day, (i * 7) % 101)
                                }
                            }
                        }
                        jobs.awaitAll()
                    }
                    val live = store.requireSnapshot()
                    val freshDb = HabitsDb(file = temp.file, io = ioDispatcher, freeBytes = { Long.MAX_VALUE })
                    val freshStore = openStore(db = freshDb, writer = writerDispatcher, clock = clock)
                    try {
                        val fresh = freshStore.requireSnapshot()
                        assertEquals(fresh.habits, live.habits)
                        assertEquals(fresh.logs, live.logs)
                        assertEquals(fresh.dayView(today), live.dayView(today))
                        assertEquals(fresh.habitStats(today), live.habitStats(today))
                    } finally {
                        freshStore.close()
                        freshDb.close()
                    }
                } finally {
                    store.close()
                }
            }
        } finally {
            workerPool.shutdownNow()
            writerPool.shutdownNow()
            ioPool.shutdownNow()
        }
    }
}
