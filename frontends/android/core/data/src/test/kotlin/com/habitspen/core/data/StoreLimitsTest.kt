package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.domain.limits.MAX_HABITS
import com.habitspen.core.domain.limits.MAX_LOGGED_HABIT_DAYS
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

/**
 * Verifies habit quota checks (512 active, 1,024 total, room restored after archiving) and that
 * ticking is never refused even with 365,000 stored entry values (stage-a.md §3 A6, §4). Parity: SH-20.
 */
public class StoreLimitsTest {

    /** SH-16, SH-20. Reopen a full history on the A01 budget, including the presence of notes. */
    @Test
    public fun `full noted history opens and adding a habit reuses the note index`() = runTest(timeout = 3.minutes) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        val count = 365
        val days = List(MAX_LOGGED_HABIT_DAYS / count) { today.minusDays(it.toLong()) }
        TempHabitsDb.open(dispatcher).use { temp ->
            val gate = temp.gate()
            repeat(count) { index ->
                val habit = seedHabit(java.util.UUID(0, index.toLong()).toString(), days.last(), index)
                gate.turn {
                    habits.put(habit, dirty = false)
                    for (day in days) {
                        entries.put(Entry(habit.id, day, 100, "ok", 1L), dirty = false)
                    }
                }
            }
            temp.db.close()
            val store = openStore(temp.db, dispatcher)
            try {
                val before = store.requireSnapshot()
                assertEquals(MAX_LOGGED_HABIT_DAYS, before.notedDays.values.sumOf { it.size })
                assertEquals(days.size, before.streaksOn(today).values.first().current)
                store.addTestHabit("One more")
                assertTrue(before.notedDays === store.requireSnapshot().notedDays)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `enforces active 512 and total 1024 habit limits and restores room after archiving`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
            try {
                // Seed 511 active habits in one fast transaction, then add #512 via habits.add.
                store.applyTurn {
                    for (i in 0 until MAX_ACTIVE_HABITS - 1) {
                        habits.put(seedHabit("a-$i", today, position = i), dirty = false)
                    }
                }
                val h512 = store.habits.add(NewHabit("Active 512", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today))
                assertIs<WriteResult.Saved<Habit>>(h512)

                // #513 refused with ActiveHabits(ADD).
                val h513 = store.habits.add(NewHabit("Active 513", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today))
                assertEquals(
                    WriteResult.Refused(LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD)),
                    h513,
                )

                // Archiving one active habit restores room to add another active habit.
                store.applyTurn {
                    val first = reads.habits().items.first()
                    habits.put(first.copy(archivedOn = today, updatedAt = 99L), dirty = true)
                }
                val restoredRoom = store.habits.add(
                    NewHabit("After Archive", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today),
                )
                assertIs<WriteResult.Saved<Habit>>(restoredRoom)

                // Fill to 1,023 live habits (600 archived + 423 active), then test #1,024 and #1,025.
                store.applyTurn {
                    val live = reads.habits().items
                    for (i in 0 until 89) {
                        val h = live[i + 1]
                        habits.put(h.copy(archivedOn = today, updatedAt = 100L), dirty = false)
                    }
                    val archivedNeeded = MAX_HABITS - 1 - live.size
                    for (i in 0 until archivedNeeded) {
                        habits.put(
                            seedHabit("arch-$i", today, position = 600 + i, archivedOn = today),
                            dirty = false,
                        )
                    }
                }
                assertEquals(MAX_HABITS - 1, store.requireSnapshot().habits.size)

                val h1024 = store.habits.add(NewHabit("Total 1024", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today))
                assertIs<WriteResult.Saved<Habit>>(h1024)
                assertEquals(MAX_HABITS, store.requireSnapshot().habits.size)

                val h1025 = store.habits.add(NewHabit("Total 1025", HabitKind.CHECK, WeekdayMask.EVERY_DAY, today))
                assertEquals(WriteResult.Refused(LimitRefusal.Habits), h1025)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `ticking succeeds even when 365000 entry values are already stored`() = runTest(timeout = 5.minutes) {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val today = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(today))
            try {
                // 365 habits x 1,000 days = 365,000 stored entry values.
                val habitCount = 365
                val daysPerHabit = MAX_LOGGED_HABIT_DAYS / habitCount
                val startDay = today.minusDays(daysPerHabit.toLong() + 1L)
                // A turn for each habit: one transaction would keep a key for all 365,000 rows.
                for (h in 0 until habitCount) {
                    store.applyTurn {
                        habits.put(seedHabit("bulk-$h", startDay, position = h), dirty = false)
                        val hid = HabitId("bulk-$h")
                        for (d in 0 until daysPerHabit) {
                            entries.put(
                                Entry(habitId = hid, day = startDay.plusDays(d.toLong()), value = 100, updatedAt = 1L),
                                dirty = false,
                            )
                        }
                    }
                }

                val saved = store.logEntry(HabitId("bulk-0"), today, 100)
                val entry = assertIs<WriteResult.Saved<Entry>>(saved).value
                assertEquals(100, entry.value)
                assertEquals(100, store.requireSnapshot().logs.getValue(HabitId("bulk-0")).valueOn(today))
            } finally {
                store.close()
            }
        }
    }

    private fun seedHabit(id: String, startDate: LocalDate, position: Int, archivedOn: LocalDate? = null): Habit =
        Habit(
            id = HabitId(id),
            name = id,
            kind = HabitKind.CHECK,
            startDate = startDate,
            schedule = listOf(ScheduleSegment(startDate, WeekdayMask.EVERY_DAY)),
            position = position,
            archivedOn = archivedOn,
            updatedAt = 1L,
        )
}
