package com.habitspen.core.database

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WRITTEN_AT = 10L
private const val LATER = 1_000L
private const val TABLES = 8
private val DAY: LocalDate = LocalDate.of(2026, 12, 22)
private val KEYS = listOf(
    SyncKey(table = SyncedTable.ROUTINES, id = "r1"),
    SyncKey(table = SyncedTable.GROUPS, id = "g1"),
    SyncKey(table = SyncedTable.HABITS, id = "h1"),
    SyncKey(table = SyncedTable.ENTRIES, id = "h1", day = "$DAY"),
    SyncKey(table = SyncedTable.DAY_NOTES, id = "$DAY"),
    SyncKey(table = SyncedTable.JOURNALS, id = "j1"),
    SyncKey(table = SyncedTable.PROMPTS, id = "p1"),
    SyncKey(table = SyncedTable.JOURNAL_ENTRIES, id = "e1"),
)

/** What sync and a guest's move do to each of the eight tables (stage-e-sync.md §4, §5, §7). */
public class SyncTablesTest {

    @Test
    public fun `a copy gets new IDs together with its links but only before confirmation`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            meta.set(MetaKey.LAST_JOURNAL_ID, "j1")
            meta.set(MetaKey.TODAY_FOLDED_GROUPS, """["g1","g10"]""")
            for (key in KEYS) {
                val hasId = key.table != SyncedTable.ENTRIES && key.table != SyncedTable.DAY_NOTES
                assertEquals(hasId, sync.changeCopyId(key, key.id + "x"))
            }
            val habit = reads.habits().items.single()
            assertEquals(HabitId("h1x"), habit.id)
            assertEquals(listOf(RoutineId("r1x")), habit.routineIds)
            assertEquals(GroupId("g1x"), habit.groupId)
            assertEquals("""["g1x","g10"]""", reads.meta(MetaKey.TODAY_FOLDED_GROUPS))
            assertEquals("j1x", reads.meta(MetaKey.LAST_JOURNAL_ID))
            assertEquals(JournalId("j1x"), reads.journalEntry(JournalEntryId("e1x"))?.journalId)
            assertEquals(1, reads.entryValuesForHabit(habit.id).items.size)
            val prompt = SyncKey(SyncedTable.PROMPTS, "p1x")
            sync.confirm(prompt, WRITTEN_AT)
            assertFalse(sync.changeCopyId(prompt, "again"))
        }
    }

    @Test
    public fun `a changed row of every table waits, is confirmed and waits no more`(): Unit = tables {
        gate.turn { putOne(dirty = true, known = false) }

        assertEquals(KEYS.map { it.table }, waiting())
        gate.turn {
            assertEquals(TABLES, reads.unsent.count())
            for (key in KEYS) {
                assertEquals(SyncState(updatedAt = WRITTEN_AT, unsent = true, known = false), sync.stateOf(key))
                sync.confirm(key, sentAt = WRITTEN_AT)
                assertEquals(SyncState(updatedAt = WRITTEN_AT, unsent = false, known = true), sync.stateOf(key))
            }
        }
        assertEquals(emptyList<SyncedTable>(), waiting())
    }

    @Test
    public fun `a row changed since it was sent is neither confirmed nor removed`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            for (key in KEYS) {
                sync.confirm(key, sentAt = WRITTEN_AT - 1)
                assertFalse(sync.removeSent(key, sentAt = WRITTEN_AT - 1))
                assertEquals(SyncState(updatedAt = WRITTEN_AT, unsent = true, known = false), sync.stateOf(key))
            }
        }
    }

    @Test
    public fun `a refused row of every table goes, and its list is published`(): Unit = tables {
        gate.turn { putOne(dirty = true, known = false) }
        for (key in KEYS) {
            val before = published.size
            gate.turn {
                assertTrue(sync.removeSent(key, sentAt = WRITTEN_AT))
                assertNull(sync.stateOf(key))
            }
            assertEquals(before + 1, published.size, "$key")
        }
    }

    @Test
    public fun `a server that lost its data gets every row again, as new`(): Unit = tables {
        gate.turn {
            putOne(dirty = false, known = true)
            sync.resendEverything()
            for (key in KEYS) {
                assertEquals(SyncState(updatedAt = WRITTEN_AT, unsent = true, known = false), sync.stateOf(key))
            }
        }
    }

    @Test
    public fun `a server taken back on purpose leaves only what was never sent`(): Unit = tables {
        gate.turn {
            putOne(dirty = false, known = true)
            groups.put(group(id = "g2", name = "Work"), dirty = true, known = false)
            sync.dropConfirmed()
            assertEquals(listOf(null), KEYS.map(sync::stateOf).distinct())
            assertEquals(listOf("g2"), reads.groups().map { it.id.value })
        }
        assertTrue(published.last().reload)
    }

    @Test
    public fun `after a long absence what does not come back is deleted`(): Unit = tables {
        gate.turn { putOne(dirty = false, known = true) }
        gate.turn {
            sync.startFresh()
            groups.put(group(id = "g1", name = "Health"), dirty = false, known = true)
            sync.finishFresh()
            assertEquals(listOf(SyncedTable.GROUPS), KEYS.filter { sync.stateOf(it) != null }.map { it.table })
        }
        assertTrue(published.last().reload)
    }

    @Test
    public fun `reading goes on behind a place and stops when told`(): Unit = tables {
        gate.turn {
            for (number in 0L until 3L) entries.put(entry(DAY.plusDays(number)), dirty = true, known = false)
            val places = ArrayList<Long>()
            reads.unsent.entries(after = 0) {
                places += it.place
                places.size < 2
            }
            assertEquals(2, places.size)
            reads.unsent.entries(after = places.last()) {
                places += it.place
                true
            }
            assertEquals(3, places.distinct().size)
        }
    }

    @Test
    public fun `a guest's phone is counted`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            dayNotes.put(DayNote(day = DAY.plusDays(1), note = " ", updatedAt = WRITTEN_AT), dirty = true)
            assertEquals(mapOf("$DAY" to 1), reads.journalEntriesPerDay())
            assertEquals(1, reads.dayNoteCount())
            assertEquals(1, reads.loggedDayCount())
        }
    }

    @Test
    public fun `before a move every row is new and the main journal wins`(): Unit = tables {
        gate.turn {
            putOne(dirty = false, known = true)
            groups.put(GroupRow.deletion(GroupId("g9"), updatedAt = WRITTEN_AT), dirty = true)
            guestMove.prepare(LATER)
            assertNull(sync.stateOf(SyncKey(table = SyncedTable.GROUPS, id = "g9")))
            assertEquals(TABLES, reads.unsent.count())
            assertEquals(LATER, sync.stateOf(SyncKey(table = SyncedTable.JOURNALS, id = "j1"))?.updatedAt)
        }
    }

    @Test
    public fun `the account's main journal takes over the phone's entries`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            guestMove.adoptAccountMainJournal(LATER)
            assertEquals(listOf("j1"), reads.journals().map { it.id.value })
            val theirs = Journal(id = JournalId("j2"), name = "Journal", isMain = true, updatedAt = WRITTEN_AT)
            journals.put(theirs, dirty = false, known = true)
            guestMove.adoptAccountMainJournal(LATER)
            assertEquals(listOf("j2"), reads.journals().map { it.id.value })
            val moved = reads.journalEntry(JournalEntryId("e1"))
            assertEquals(JournalId("j2") to LATER, moved?.journalId to moved?.updatedAt)
        }
    }

    @Test
    public fun `a Group of the same name becomes the account's`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            groups.put(group(id = "g2", name = " HEALTH "), dirty = false, known = true)
            groups.put(group(id = "g3", name = "Work"), dirty = true, known = false)
            guestMove.joinSameNamedGroups(LATER)
            assertEquals(setOf("g2", "g3"), reads.groups().map { it.id.value }.toSet())
            assertEquals(listOf(GroupId("g2")), reads.habits().items.map { it.groupId })
        }
    }

    @Test
    public fun `entries whose journal is gone move to the main one`(): Unit = tables {
        gate.turn {
            putOne(dirty = true, known = false)
            assertTrue(sync.removeSent(SyncKey(table = SyncedTable.JOURNALS, id = "j1"), sentAt = WRITTEN_AT))
            guestMove.moveOrphansTo(JournalId("j2"), LATER)
            assertEquals(JournalId("j2"), reads.journalEntry(JournalEntryId("e1"))?.journalId)
        }
    }

    @Test
    public fun `a file that isn't open answers instead of throwing`(): Unit = tables {
        assertEquals(GateResult.Ok(0), temp.db.tryReadOnReader { unsent.count() })
        temp.db.close()
        assertEquals(GateResult.Failed(OpenProblem.Corrupt), temp.db.tryReadOnReader { unsent.count() })
    }
}

private class Tables(val temp: TempHabitsDb, val gate: WriteGate, val published: List<ChangeSet>) {
    /** The tables that hold an unsent row, in the order they go up. */
    suspend fun waiting(): List<SyncedTable> = temp.db.readOnReader {
        buildList {
            unsent.routines { add(SyncedTable.ROUTINES) }
            unsent.groups { add(SyncedTable.GROUPS) }
            unsent.habits { add(SyncedTable.HABITS) }
            unsent.entries(after = 0) { add(SyncedTable.ENTRIES) }
            unsent.dayNotes { add(SyncedTable.DAY_NOTES) }
            unsent.journals { add(SyncedTable.JOURNALS) }
            unsent.prompts { add(SyncedTable.PROMPTS) }
            unsent.journalEntries(after = 0) { add(SyncedTable.JOURNAL_ENTRIES) }
        }
    }
}

private fun tables(test: suspend Tables.() -> Unit): Unit = runTest {
    val dispatcher = StandardTestDispatcher(testScheduler)
    TempHabitsDb.open(io = dispatcher).use { temp ->
        val published = ArrayList<ChangeSet>()
        val gate = temp.gate(writer = dispatcher) { changeSet ->
            if (changeSet.isEmpty) null else { -> published.add(changeSet) }
        }
        Tables(temp, gate, published).test()
    }
}

private fun group(id: String, name: String): Group =
    Group(id = GroupId(id), name = name, position = 0, updatedAt = WRITTEN_AT)

private fun entry(day: LocalDate): Entry =
    Entry(habitId = HabitId("h1"), day = day, value = 100, note = "5k", updatedAt = WRITTEN_AT)

/** One row in each of the eight tables. */
private fun WriteTx.putOne(dirty: Boolean, known: Boolean) {
    val routine = Routine(id = RoutineId("r1"), name = "Morning", color = ColorKey.ORANGE, updatedAt = WRITTEN_AT)
    val habit = Habit(
        id = HabitId("h1"),
        name = "Run",
        kind = HabitKind.CHECK,
        startDate = DAY,
        schedule = listOf(ScheduleSegment(DAY, WeekdayMask.EVERY_DAY)),
        routineIds = listOf(routine.id),
        groupId = GroupId("g1"),
        updatedAt = WRITTEN_AT,
    )
    val journalEntry = JournalEntry(
        id = JournalEntryId("e1"),
        journalId = JournalId("j1"),
        day = DAY,
        entryAt = Instant.ofEpochMilli(1_700_000_000_000L),
        body = "Felt strong",
        updatedAt = WRITTEN_AT,
    )
    val journal = Journal(id = JournalId("j1"), name = "Journal", isMain = true, updatedAt = WRITTEN_AT)
    val prompt = JournalPrompt(id = PromptId("p1"), text = "What worked?", position = 0, updatedAt = WRITTEN_AT)
    routines.put(routine, dirty = dirty, known = known)
    groups.put(group(id = "g1", name = "Health"), dirty = dirty, known = known)
    habits.put(habit, dirty = dirty, known = known)
    entries.put(entry(DAY), dirty = dirty, known = known)
    dayNotes.put(DayNote(day = DAY, note = "Good day", updatedAt = WRITTEN_AT), dirty = dirty, known = known)
    journals.put(journal, dirty = dirty, known = known)
    journalPrompts.put(prompt, dirty = dirty, known = known)
    journalEntries.put(journalEntry, dirty = dirty, known = known)
}
