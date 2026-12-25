package com.habitspen.core.data

import com.habitspen.core.database.HabitRow
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.domain.limits.MAX_POSITION
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import com.habitspen.core.testing.noServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Ports the Stage A test cases from Flutter's `repository_test.dart`, plus [WriteResult.Gone] and
 * [StoreState.CannotOpen] retry behavior (stage-a.md §2.4, §3 A6). Parity: SH-17, SY-01.
 */
public class RepositoryParityTest {

    @Test
    public fun `day view scores by importance and counts what is logged`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(mon))
            try {
                val read = store.addTestHabit("Read", HabitKind.CHECK, importance = Importance.HIGH, startDate = mon)
                val study = store.addTestHabit("Study", HabitKind.PERCENT, importance = Importance.LOW, startDate = mon)
                store.addTestHabit("No sugar", HabitKind.AVOID, importance = Importance.MEDIUM, startDate = mon)

                assertEquals(0.0, store.requireSnapshot().dayView(mon).totals.score)
                store.logEntry(read.id, mon, 100)
                store.logEntry(study.id, mon, 70, note = "two chapters")

                val view = store.requireSnapshot().dayView(mon)
                assertEquals(61.7, view.totals.score)
                assertEquals(3, view.totals.due)
                assertEquals(2, view.totals.done)
                assertEquals(2, view.totals.logged)
                assertTrue(view.items[1].hasNote)
                assertEquals("two chapters", store.entryNote(study.id, mon))
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `every change is queued and publishes a newer revision`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(mon))
            try {
                val rev0 = store.requireSnapshot().revision
                val read = store.addTestHabit("Read", HabitKind.CHECK, startDate = mon)
                val rev1 = store.requireSnapshot().revision
                store.logEntry(read.id, mon, 100)
                val rev2 = store.requireSnapshot().revision
                store.setDayNote(mon, "Good day")
                val rev3 = store.requireSnapshot().revision

                assertEquals(rev0 + 1L, rev1)
                assertEquals(rev1 + 1L, rev2)
                assertEquals(rev2 + 1L, rev3)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `editing the value keeps the note and clearing removes the entry`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(mon))
            try {
                val study = store.addTestHabit("Study", HabitKind.PERCENT, startDate = mon)
                store.logEntry(study.id, mon, 40, note = "tired")
                store.logEntry(study.id, mon, 80)
                assertEquals("tired", store.entryNote(study.id, mon))
                assertEquals(80, store.requireSnapshot().dayView(mon).items.single().value)

                store.clearEntry(study.id, mon)
                assertNull(store.requireSnapshot().dayView(mon).items.single().value)
                assertNull(store.entryNote(study.id, mon))

                store.logEntry(study.id, mon, 10)
                assertEquals("", store.entryNote(study.id, mon))
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `check and avoid values are stored as 0 or 100`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(mon))
            try {
                val check = store.addTestHabit("Read", HabitKind.CHECK, startDate = mon)
                val avoid = store.addTestHabit("No sugar", HabitKind.AVOID, startDate = mon)

                val c60 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(check.id, mon, 60)).value
                assertEquals(0, c60.value)
                val c150 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(check.id, mon, 150)).value
                assertEquals(100, c150.value)

                val a99 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(avoid.id, mon, 99)).value
                assertEquals(0, a99.value)
                val a100 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(avoid.id, mon, 100)).value
                assertEquals(100, a100.value)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `each edit gets a newer timestamp than the one before`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        val clock = testClock(mon)
        clock.setEpochMillis(5_000L)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
            try {
                val read = store.addTestHabit("Read", HabitKind.PERCENT, startDate = mon)
                val e1 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(read.id, mon, 20)).value
                val e2 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(read.id, mon, 40)).value
                val e3 = assertIs<WriteResult.Saved<Entry>>(store.logEntry(read.id, mon, 60)).value
                assertTrue(e2.updatedAt > e1.updatedAt)
                assertTrue(e3.updatedAt > e2.updatedAt)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `clearEntry hands back cleared value and note for Undo and is no-op when empty`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val start = LocalDate.of(2026, 11, 1)
        val day = LocalDate.of(2026, 11, 18)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(day))
            try {
                val read = store.addTestHabit("Read", HabitKind.PERCENT, startDate = start)
                store.logEntry(read.id, day, 60, note = "Chapter 3")

                val cleared = assertIs<WriteResult.Saved<Entry?>>(store.clearEntry(read.id, day)).value
                assertEquals(60, cleared?.value)
                assertEquals("Chapter 3", cleared?.note)
                assertEquals(0, store.requireSnapshot().dayView(day).totals.logged)

                val snapAfterClear = store.requireSnapshot()
                assertEquals(WriteResult.Saved(null), store.clearEntry(read.id, day))
                assertSame(snapAfterClear, store.requireSnapshot())

                store.logEntry(read.id, day, checkNotNull(cleared).value, note = cleared.note)
                assertEquals(60, store.requireSnapshot().dayView(day).items.single().value)
                assertEquals("Chapter 3", store.entryNote(read.id, day))
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `addHabit clamps position to at most 100000 including archived habits`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val mon = LocalDate.of(2026, 3, 2)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(mon))
            try {
                store.applyTurn {
                    habits.put(
                        Habit(
                            id = HabitId("legacy"),
                            name = "Legacy",
                            kind = HabitKind.CHECK,
                            startDate = mon,
                            schedule = listOf(ScheduleSegment(mon, WeekdayMask.EVERY_DAY)),
                            position = MAX_POSITION,
                            archivedOn = mon,
                            updatedAt = 1L,
                        ),
                        dirty = false,
                    )
                }
                val added = store.addTestHabit("  Next habit  ", HabitKind.CHECK, startDate = mon)
                assertEquals("Next habit", added.name)
                assertEquals(MAX_POSITION, added.position)
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `logEntry and clearEntry return Gone without writing when habit was deleted`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val day = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(db = temp.db, writer = dispatcher, clock = testClock(day))
            try {
                val h = store.addTestHabit("Temp", startDate = day)
                store.applyTurn {
                    habits.put(HabitRow.deletion(h.id, h.kind, h.startDate, updatedAt = 99L), dirty = true)
                }
                val snapBefore = store.requireSnapshot()
                assertEquals(WriteResult.Gone, store.logEntry(h.id, day, 100))
                assertEquals(WriteResult.Gone, store.clearEntry(h.id, day))
                assertSame(snapBefore, store.requireSnapshot())
            } finally {
                store.close()
            }
        }
    }

    @Test
    public fun `CannotOpen stays intact and Try again recovers once file is restored`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val day = LocalDate.of(2026, 6, 30)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val goodStore = openStore(db = temp.db, writer = dispatcher, clock = testClock(day))
            goodStore.addTestHabit("Survives", startDate = day)
            goodStore.close()
            temp.db.close()

            val backupBytes = temp.file.readBytes()
            val backupWal = if (temp.walFile.exists()) temp.walFile.readBytes() else null
            temp.file.writeBytes("not a sqlite file at all".toByteArray(StandardCharsets.UTF_8))

            val db = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
            val store = HabitStore(
                db = db,
                clock = testClock(day),
                writer = dispatcher,
                figureBudgetBytes = DEFAULT_TEST_BUDGET_BYTES,
                backupFiles = testBackupFiles(dispatcher),
                server = noServer(dispatcher),
            )
            try {
                store.open()
                val failedState = store.state.first { it !is StoreState.Opening }
                assertEquals(StoreState.CannotOpen(OpenProblem.Corrupt), failedState)

                // Restore valid file and call open() again (Try again).
                temp.file.writeBytes(backupBytes)
                if (backupWal != null) temp.walFile.writeBytes(backupWal)
                store.open()
                val recovered = store.state.first { it is StoreState.Ready }
                val snap = assertIs<StoreState.Ready>(recovered).snapshot
                assertEquals("Survives", snap.habits.single().name)

                // Calling open() when already Ready does nothing.
                store.open()
                assertSame(snap, store.requireSnapshot())
            } finally {
                store.close()
                db.close()
            }
        }
    }
}
