package com.habitspen.core.database

import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test

/** What the journal and the Habit page read on demand (`stage-c.md §3.2`). */
public class JournalReadsTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 22)
    private val habit = HabitId("h1")
    private val journal = JournalId("j1")

    private fun entry(id: String, on: LocalDate, at: Long, mood: Mood? = null, linked: Boolean = false) = JournalEntry(
        id = JournalEntryId(id),
        journalId = journal,
        day = on,
        entryAt = Instant.ofEpochMilli(at),
        body = "text of $id",
        mood = mood,
        link = if (linked) JournalLink.ToHabit(habit) else null,
        updatedAt = 1L,
    )

    @Test
    public fun `entries, moods and notes are read newest first, without what was deleted`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val gate = temp.gate(writer = dispatcher) { null }
            gate.turn {
                journals.put(Journal(id = journal, name = "Journal", isMain = true, updatedAt = 1L), dirty = false)
                journalEntries.put(entry("old", on = day.minusDays(2), at = 1L, mood = Mood.LOW), dirty = false)
                journalEntries.put(entry("early", on = day, at = 2L, linked = true), dirty = false)
                journalEntries.put(entry("late", on = day, at = 3L, mood = Mood.GREAT), dirty = false)
                journalEntries.put(entry("gone", on = day, at = 4L, linked = true), dirty = false)
                journalEntries.put(
                    JournalEntryRow.deletion(JournalEntryId("gone"), day, Instant.ofEpochMilli(4L), updatedAt = 2L),
                    dirty = true,
                )
                entries.put(Entry(habit, day.minusDays(1), value = 100, note = "ran", updatedAt = 1L), dirty = false)
                entries.put(Entry(habit, day, value = 100, note = "", updatedAt = 1L), dirty = false)
            }

            temp.db.readOnReader {
                val all = buildList { this@readOnReader.journal.forEachEntry { add(it.id.value) } }
                assertEquals(listOf("late", "early", "old"), all)
                assertEquals(listOf("early"), this.journal.entriesOf(habit).map { it.id.value })
                assertEquals(3, this.journal.entryCount())
                assertEquals(2, this.journal.entryCountOn(day))
                assertEquals(0, this.journal.entryCountOn(day.plusDays(1)))
                val moods = this.journal.moods(first = day.minusDays(2), last = day.minusDays(1))
                assertEquals(listOf("old" to "low"), moods.map { it.id to it.mood })
                assertNull(this.journal.moods(first = day, last = day).single { it.id == "early" }.mood)
                assertEquals(1, this.journal.storedJournalRows())
                assertEquals(listOf("ran"), this.journal.notesOf(habit).map { it.note })
            }

            gate.turn {
                assertNull(journalEntries.find(JournalEntryId("none")))
                assertEquals("late", journalEntries.find(JournalEntryId("late"))?.id)
                journalEntries.deleteAllOf(journal)
            }
            assertEquals(0, temp.db.readOnReader { this.journal.entryCount() })
        }
    }
}
