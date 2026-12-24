package com.habitspen.core.database

import com.habitspen.core.model.BackupRecord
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
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.RecordKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val DAY: LocalDate = LocalDate.of(2026, 12, 1)
private val ROUTINE = Routine(id = RoutineId("r"), name = "Morning")
private val GROUP = Group(id = GroupId("g"), name = "Health")
private val HABIT = Habit(
    id = HabitId("h"),
    name = "Read",
    kind = HabitKind.CHECK,
    startDate = DAY,
    schedule = emptyList(),
    routineIds = listOf(ROUTINE.id),
    groupId = GROUP.id,
)
private val JOURNAL = Journal(id = JournalId("j"), name = "Journal", isMain = true)
private val WRITTEN = JournalEntry(
    id = JournalEntryId("e"),
    journalId = JOURNAL.id,
    day = DAY,
    entryAt = Instant.EPOCH,
    body = "Text",
    link = JournalLink.ToHabit(HABIT.id),
)

private val ONE_OF_EACH: List<BackupRecord> = listOf(
    BackupRecord.OfRoutine(ROUTINE),
    BackupRecord.OfGroup(GROUP),
    BackupRecord.OfHabit(HABIT),
    BackupRecord.OfEntry(Entry(habitId = HABIT.id, day = DAY, value = 100)),
    BackupRecord.OfDayNote(DayNote(day = DAY, note = "Note")),
    BackupRecord.OfJournal(JOURNAL),
    BackupRecord.OfJournalEntry(WRITTEN),
    BackupRecord.OfPrompt(JournalPrompt(id = PromptId("p"), text = "Why?")),
)

public class StageDbTest {
    private val folder: File = Files.createTempDirectory("stage-test-").toFile()

    private fun stage(): StageDb = StageDb.create(File(folder, "stage.db"))

    private fun filled(records: List<BackupRecord>): StageDb = stage().also { stage ->
        records.forEach { assertTrue(stage.add(it)) }
        stage.finish()
    }

    @Test
    public fun `every kind of record is kept once and counted`() {
        stage().use { stage ->
            for (record in ONE_OF_EACH) {
                assertTrue(stage.add(record))
                assertFalse(stage.add(record), "A second $record")
            }
            stage.finish()
            val counts = stage.counts()
            val held = with(counts) { listOf(habits, activeHabits, routines, groups) }
            val written = with(counts) { listOf(entries, journals, journalEntries, busiestDay) }
            assertEquals(expected = listOf(1, 1, 1, 1), actual = held)
            assertEquals(expected = listOf(1, 1, 1, 1), actual = written)
            assertFalse(stage.hasBrokenLinks())
        }
    }

    @Test
    public fun `a record put over one of the same key replaces it`() {
        stage().use { stage ->
            val logged = BackupRecord.OfEntry(Entry(habitId = HABIT.id, day = DAY, value = 100))
            assertTrue(stage.put(logged))
            assertFalse(stage.put(logged.copy(value = logged.value.copy(value = 0))))
            stage.finish()
            assertEquals(expected = 1, actual = stage.counts().entries)
        }
    }

    @Test
    public fun `a phone's records and the stage's are counted and added together`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val file = File(folder, "stage.db")
        filled(ONE_OF_EACH).close()
        TempHabitsDb.open(dispatcher).use { temp ->
            val gate = temp.gate()
            val counted = gate.exclusive {
                open()
                withStage(file) {
                    tx {
                        val before = reads.phoneCounts()
                        val busiest = reads.busiestMergedDay()
                        mergeFromStage()
                        Triple(first = before.habits, second = busiest, third = reads.phoneCounts())
                    }
                }
            }
            val (habitsBefore, busiest, after) = counted
            assertEquals(expected = 0, actual = habitsBefore)
            assertEquals(expected = 1, actual = busiest)
            val held = with(after) { listOf(habits, activeHabits, routines, journalEntries, prompts, storedEntries) }
            assertEquals(expected = listOf(1, 1, 1, 1, 1, 1), actual = held)
        }
    }

    @Test
    public fun `a kind of record can be forgotten`() {
        stage().use { stage ->
            ONE_OF_EACH.forEach { stage.add(it) }
            RecordKind.entries.forEach(stage::clear)
            stage.finish()
            assertEquals(expected = 0, actual = stage.counts().habits)
            assertEquals(expected = 0, actual = stage.counts().busiestDay)
        }
    }

    @Test
    public fun `a link to nothing is found`() {
        val broken = listOf(
            // A logged day of no habit.
            listOf(ONE_OF_EACH[3]),
            // A habit in no Routine of the file.
            listOf(ONE_OF_EACH[2]),
            // An entry of a journal that isn't there.
            listOf(BackupRecord.OfJournalEntry(WRITTEN.copy(link = null))),
            // Journals and no main one.
            listOf(BackupRecord.OfJournal(JOURNAL.copy(isMain = false))),
        )
        for (records in broken) {
            filled(records).use { assertTrue(it.hasBrokenLinks(), "$records") }
        }
    }

    @Test
    public fun `a Group the file lacks leaves its habit ungrouped`() {
        filled(listOf(ONE_OF_EACH[0], ONE_OF_EACH[2])).use { stage ->
            stage.ungroupUnknownGroups()
            assertFalse(stage.hasBrokenLinks())
            assertEquals(expected = 0, actual = stage.counts().groups)
        }
    }

    @Test
    public fun `the stage takes the place of everything and reads back`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val file = File(folder, "stage.db")
        filled(ONE_OF_EACH).close()
        TempHabitsDb.open(dispatcher).use { temp ->
            val gate = temp.gate()
            gate.exclusive {
                open()
                withStage(file) { tx { assertTrue(replaceAllFromStage()) } }
            }
            val read = temp.db.readOnReader {
                val habits = ArrayList<String>()
                val logged = ArrayList<Entry>()
                val notes = ArrayList<DayNote>()
                forEachHabitRow { habits.add(it.name) }
                forEachEntry { logged.add(it) }
                forEachDayNote { notes.add(it) }
                Triple(habits, logged.single().value, notes.single().note)
            }
            assertEquals(expected = Triple(listOf("Read"), 100, "Note"), actual = read)
        }
    }

    @Test
    public fun `a stage that can't be written is told and not thrown`() {
        val folderInTheWay = File(folder, "in-the-way").apply { File(this, "child").mkdirs() }
        assertNull(unlessSqliteFails { StageDb.create(folderInTheWay) })
        assertEquals(expected = "written", actual = unlessSqliteFails { "written" })
    }
}
