package com.habitspen.core.data

import com.habitspen.core.database.EntryRow
import com.habitspen.core.model.HabitKind
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.time.LocalDate
import kotlin.test.Test

/** SH-16, SH-17, SY-01 and SY-07. Compare overlapping reads and mixed edits with the saved rows. */
public class SnapshotConsistencyTest {

    private val day = LocalDate.of(2026, 6, 30)

    @Test
    public fun `stats first cached during preparation cannot survive a tick unpatched`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(dispatcher).use { temp ->
            var readDuringPatch: (() -> Unit)? = null
            val hooks = FiguresHooks(onHabitStatsComputed = {
                val read = readDuringPatch
                readDuringPatch = null
                read?.invoke()
            })
            val store = openStore(temp.db, dispatcher, figuresHooks = hooks)
            try {
                val habit = store.addTestHabit("Walk")
                val old = store.requireSnapshot()
                val tomorrow = day.plusDays(1)
                old.habitStats(day)
                readDuringPatch = { old.habitStats(tomorrow) }
                store.logEntry(habit.id, day, 100)

                val live = store.requireSnapshot()
                val cached = live.habitStats(tomorrow)
                store.trimMemoryNow()
                assertEquals(live.habitStats(tomorrow), cached)
                assertEquals(0, old.habitStats(tomorrow).getValue(habit.id).streaks.current)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `changing both value and nonempty note refreshes readers once`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(dispatcher).use { temp ->
            val store = openStore(temp.db, dispatcher)
            try {
                val habit = store.addTestHabit("Read", HabitKind.PERCENT)
                store.logEntry(habit.id, day, 10, "First")
                val before = store.requireSnapshot()
                store.logEntry(habit.id, day, 20, "Second")
                val after = store.requireSnapshot()
                assertEquals("Second", store.entryNote(habit.id, day))
                assertEquals(before.notesRevision + 1, after.notesRevision)
                store.logEntry(habit.id, day, 30)
                assertEquals(after.notesRevision, store.requireSnapshot().notesRevision)
                store.applyTurn {
                    val edit = EntryRow(habitId = habit.id.value, day = day.toString(), value = 30, note = "Third")
                    entries.put(edit, dirty = true)
                    entries.put(edit.copy(value = 40), dirty = true)
                }
                val last = store.requireSnapshot()
                assertEquals(after.notesRevision + 1, last.notesRevision)
                assertSame(before.habits, last.habits)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `skipped entry count stays accurate across insert habit edit and deletion`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(dispatcher).use { temp ->
            val store = openStore(temp.db, dispatcher)
            try {
                val habit = store.addTestHabit("Read")
                val invalid = EntryRow(habitId = habit.id.value, day = "2026-02-30", value = 100)
                store.applyTurn { entries.put(invalid, dirty = false) }
                val inserted = store.requireSnapshot()
                store.applyTurn { markReload() }
                val loaded = store.requireSnapshot()
                store.addTestHabit("Write")
                val edited = store.requireSnapshot()
                store.applyTurn { entries.put(invalid.copy(deleted = true), dirty = false) }
                val snapshots = listOf(inserted, loaded, edited, store.requireSnapshot())
                assertEquals(listOf(1, 1, 1, 0), snapshots.map { it.diagnostics.skippedRows })
            } finally {
                store.close()
            }
        }
    }
}
