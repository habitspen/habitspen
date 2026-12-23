package com.habitspen.core.data

import com.habitspen.core.domain.limits.MAX_HABITS
import com.habitspen.core.domain.scoring.MAX_HISTORY_DAYS
import com.habitspen.core.domain.scoring.Plan
import com.habitspen.core.domain.scoring.streaks
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Verifies [HabitStore.trimMemory], stale-generation rejection during an in-flight computation,
 * and the byte budget over 1,024 habits with ten years of history (04 §8.1, §9, §10, stage-a.md §4).
 * Parity: SH-16, H9.
 */
public class TrimMemoryTest {

    @Test
    public fun `trimMemory drops figures without changing snapshot and recomputes equal values`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
            try {
                val h = store.addTestHabit("Run", startDate = today.minusDays(10))
                store.logEntry(h.id, today.minusDays(1), 100)
                store.logEntry(h.id, today, 100)

                val snapBefore = store.requireSnapshot()
                val viewBefore = snapBefore.dayView(today)
                val statsBefore = snapBefore.habitStats(today)
                val streaksBefore = snapBefore.streaksOn(today)
                val scoresBefore = snapBefore.scores(start = today.minusDays(6), end = today)
                val runBefore = snapBefore.perfectRunBefore(today)
                val earliestBefore = snapBefore.earliestDataDay(today)
                assertTrue(store.figures.cachedEntryCount > 0)
                val genBefore = store.figures.generation

                store.trimMemoryNow()

                val snapAfter = store.requireSnapshot()
                assertSame(snapBefore, snapAfter)
                assertEquals(genBefore + 1L, store.figures.generation)
                assertEquals(0, store.figures.cachedEntryCount)
                assertEquals(0L, store.figures.estimatedBytes)

                assertEquals(viewBefore, snapAfter.dayView(today))
                assertEquals(statsBefore, snapAfter.habitStats(today))
                assertEquals(streaksBefore, snapAfter.streaksOn(today))
                assertEquals(scoresBefore, snapAfter.scores(start = today.minusDays(6), end = today))
                assertEquals(runBefore, snapAfter.perfectRunBefore(today))
                assertEquals(earliestBefore, snapAfter.earliestDataDay(today))
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `figure still being computed when trim arrives returns result without storing it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        var triggerTrimOnce = false
        var storeRef: HabitStore? = null
        val hooks = FiguresHooks(
            onBeforeStore = {
                if (triggerTrimOnce) {
                    triggerTrimOnce = false
                    storeRef?.figures?.trim()
                }
            },
        )
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today), figuresHooks = hooks)
            storeRef = store
            try {
                val h = store.addTestHabit("Read", startDate = today.minusDays(5))
                store.logEntry(h.id, today, 100)
                val snap = store.requireSnapshot()
                assertEquals(0, store.figures.cachedEntryCount)

                triggerTrimOnce = true
                val computed = snap.dayView(today)
                assertEquals(100.0, computed.totals.score)
                assertEquals(0, store.figures.cachedEntryCount)
                assertEquals(0L, store.figures.estimatedBytes)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `older snapshot computes directly without polluting Figures cache`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
            try {
                val h = store.addTestHabit("Water", startDate = today.minusDays(5))
                val oldSnap = store.requireSnapshot()
                store.logEntry(h.id, today, 100)
                val newSnap = store.requireSnapshot()

                assertEquals(0.0, oldSnap.dayView(today).totals.score)
                assertEquals(0, store.figures.cachedEntryCount)
                assertEquals(100.0, newSnap.dayView(today).totals.score)
                assertEquals(1, store.figures.cachedEntryCount)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `byte budget holds across 1024 habits with ten years of history`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val tenYearsAgo = today.minusDays(MAX_HISTORY_DAYS.toLong())
        val budgetBytes = 4L * 1024L * 1024L

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(
                db = temp.db,
                writer = dispatcher,
                clock = testClock(today),
                budgetBytes = budgetBytes,
            )
            try {
                store.applyTurn {
                    for (i in 0 until MAX_HABITS) {
                        habits.put(
                            Habit(
                                id = HabitId("tenyr-$i"),
                                name = "Habit $i",
                                kind = HabitKind.CHECK,
                                startDate = tenYearsAgo,
                                schedule = listOf(ScheduleSegment(tenYearsAgo, WeekdayMask.EVERY_DAY)),
                                position = i,
                                updatedAt = 1L,
                            ),
                            dirty = false,
                        )
                    }
                }
                val snap = store.requireSnapshot()
                val allStreaks = snap.streaksOn(today)

                assertEquals(MAX_HABITS, allStreaks.size)
                assertTrue(
                    store.figures.estimatedBytes <= budgetBytes,
                    "Expected estimatedBytes (${store.figures.estimatedBytes}) <= budgetBytes ($budgetBytes)",
                )
                assertTrue(store.figures.cachedEntryCount < MAX_HABITS)
                val sampleHabit = snap.habits.first()
                assertEquals(
                    streaks(Plan(sampleHabit), com.habitspen.core.domain.scoring.HabitLog.EMPTY, today),
                    allStreaks.getValue(sampleHabit.id),
                )
            } finally {
                store.close()
            }
        }
    }
}
