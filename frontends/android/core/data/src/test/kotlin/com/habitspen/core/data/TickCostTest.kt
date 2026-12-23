package com.habitspen.core.data

import com.habitspen.core.model.HabitId
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test

/**
 * Verifies that a tick preserves list and unaffected-log identity and recomputes derived figures
 * only for the ticked habit, verified via [FiguresHooks] rather than wall-clock timing
 * (04 §8.2, stage-a.md §3 A6, §4).
 */
public class TickCostTest {

    @Test
    public fun `tick keeps every list and other logs identical and recomputes only the ticked habit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val start = LocalDate.of(2026, 5, 1)
        val statsComputed = ArrayList<HabitId>()
        val streakTablesBuilt = ArrayList<HabitId>()
        val hooks = FiguresHooks(
            onHabitStatsComputed = { statsComputed.add(it) },
            onStreakTableBuilt = { streakTablesBuilt.add(it) },
        )

        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today), figuresHooks = hooks)
            try {
                val habits = List(5) { i -> store.addTestHabit("Habit $i", startDate = start) }
                for (h in habits) {
                    store.logEntry(h.id, today.minusDays(1), 100)
                }

                val before = store.requireSnapshot()
                before.habitStats(today)
                before.streaksOn(today)
                assertEquals(5, statsComputed.size)
                assertEquals(5, streakTablesBuilt.size)

                statsComputed.clear()
                streakTablesBuilt.clear()

                val target = habits[2]
                store.logEntry(target.id, today, 100)
                val after = store.requireSnapshot()

                assertSame(before.habits, after.habits)
                assertSame(before.routines, after.routines)
                assertSame(before.groups, after.groups)
                assertSame(before.journals, after.journals)
                assertSame(before.prompts, after.prompts)
                assertSame(before.meta, after.meta)

                for (h in habits) {
                    if (h.id == target.id) {
                        assertNotSame(before.logs[h.id], after.logs[h.id])
                    } else {
                        assertSame(before.logs[h.id], after.logs[h.id])
                    }
                }

                // Read habitStats and streaksOn after the tick: only target should have been recomputed.
                val stats = after.habitStats(today)
                val streaks = after.streaksOn(today)
                assertEquals(listOf(target.id), statsComputed)
                assertEquals(listOf(target.id), streakTablesBuilt)
                assertEquals(2, stats.getValue(target.id).streaks.current)
                assertEquals(2, streaks.getValue(target.id).current)
            } finally {
                store.close()
            }
        }
    }
}
