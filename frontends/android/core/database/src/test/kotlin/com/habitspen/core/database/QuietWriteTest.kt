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
import kotlin.test.assertTrue

/**
 * Verifies quiet writes (`changes() = 0` produces empty [ChangeSet] and no publication),
 * H10 value-vs-note-only classification, and observable vs bookkeeping `meta` keys
 * (04 §4, §8.2, §10, 04c §5). Parity: SY-01, SY-07, H10.
 */
public class QuietWriteTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 22)

    @Test
    public fun `identical upserts across all eight tables produce empty ChangeSet and publish nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val published = ArrayList<ChangeSet>()
            val gate = temp.gate(writer = dispatcher) { changeSet ->
                if (changeSet.isEmpty) null else { -> published.add(changeSet) }
            }

            val routine = Routine(id = RoutineId("r1"), name = "Morning", color = ColorKey.ORANGE, updatedAt = 10L)
            val group = Group(id = GroupId("g1"), name = "Health", position = 0, updatedAt = 10L)
            val habit = Habit(
                id = HabitId("h1"),
                name = "Run",
                kind = HabitKind.CHECK,
                startDate = day,
                schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
                routineIds = listOf(routine.id),
                groupId = group.id,
                updatedAt = 10L,
            )
            val entry = Entry(habitId = habit.id, day = day, value = 100, note = "5k", updatedAt = 10L)
            val dayNote = DayNote(day = day, note = "Good day", updatedAt = 10L)
            val journal = Journal(id = JournalId("j1"), name = "Journal", isMain = true, updatedAt = 10L)
            val journalEntry = JournalEntry(
                id = JournalEntryId("je1"),
                journalId = journal.id,
                day = day,
                entryAt = Instant.ofEpochMilli(1_700_000_000_000L),
                body = "Felt strong",
                updatedAt = 10L,
            )
            val prompt = JournalPrompt(id = PromptId("p1"), text = "What worked?", position = 0, updatedAt = 10L)

            // First write: inserts all 8 rows -> 1 publication.
            gate.turn {
                assertTrue(routines.put(routine, dirty = false, known = true))
                assertTrue(groups.put(group, dirty = false, known = true))
                assertTrue(habits.put(habit, dirty = false, known = true))
                assertTrue(entries.put(entry, dirty = false, known = true))
                assertTrue(dayNotes.put(dayNote, dirty = false, known = true))
                assertTrue(journals.put(journal, dirty = false, known = true))
                assertTrue(journalEntries.put(journalEntry, dirty = false, known = true))
                assertTrue(journalPrompts.put(prompt, dirty = false, known = true))
            }
            assertEquals(1, published.size)

            // Second write with identical rows: every upsert reports changes() == 0, nothing published.
            gate.turn {
                assertFalse(routines.put(routine, dirty = false, known = true))
                assertFalse(groups.put(group, dirty = false, known = true))
                assertFalse(habits.put(habit, dirty = false, known = true))
                assertFalse(entries.put(entry, dirty = false, known = true))
                assertFalse(dayNotes.put(dayNote, dirty = false, known = true))
                assertFalse(journals.put(journal, dirty = false, known = true))
                assertFalse(journalEntries.put(journalEntry, dirty = false, known = true))
                assertFalse(journalPrompts.put(prompt, dirty = false, known = true))
            }
            assertEquals(1, published.size, "Quiet round must not publish a new snapshot")
        }
    }

    @Test
    public fun `entry value changes and note-only changes are tracked separately in ChangeSet`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val seen = ArrayList<ChangeSet>()
            val gate = temp.gate(writer = dispatcher) { changeSet ->
                if (changeSet.isEmpty) null else { -> seen.add(changeSet) }
            }
            val habitId = HabitId("h-note")
            val key = EntryKey(habitId, day)

            // Initial value insert -> valueChanges.
            gate.turn {
                entries.put(Entry(habitId = habitId, day = day, value = 50, note = "", updatedAt = 1L), dirty = true)
            }
            assertEquals(setOf(key), seen.last().valueChanges)
            assertTrue(seen.last().noteOnlyChanges.isEmpty())

            // Edit note while keeping value = 50 -> noteOnlyChanges (H10).
            gate.turn {
                entries.put(
                    Entry(habitId = habitId, day = day, value = 50, note = "Halfway there", updatedAt = 2L),
                    dirty = true,
                )
            }
            assertTrue(seen.last().valueChanges.isEmpty())
            assertEquals(setOf(key), seen.last().noteOnlyChanges)

            // Verify reader connection sees the note.
            assertEquals("Halfway there", temp.db.entryNote(habitId, day))
            assertEquals(setOf(habitId), temp.db.habitsWithNoteOn(day))

            // Deleting the entry changes live value (50 -> null) -> valueChanges.
            gate.turn {
                entries.put(EntryRow.deletion(habitId = habitId, day = day, updatedAt = 3L), dirty = true)
            }
            assertEquals(setOf(key), seen.last().valueChanges)
            assertTrue(seen.last().noteOnlyChanges.isEmpty())
            assertEquals(null, temp.db.entryNote(habitId, day))
        }
    }

    @Test
    public fun `bookkeeping meta writes publish nothing while observable meta writes publish only when changed`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            TempHabitsDb.open(io = dispatcher).use { temp ->
                val seen = ArrayList<ChangeSet>()
                val gate = temp.gate(writer = dispatcher) { changeSet ->
                    if (changeSet.isEmpty) null else { -> seen.add(changeSet) }
                }

                // Bookkeeping key -> written to disk, ChangeSet is empty, nothing published.
                gate.turn {
                    assertTrue(meta.set(MetaKey.CURSOR, "c-1"))
                    assertTrue(meta.set(MetaKey.WIPE_PENDING, "1"))
                }
                assertTrue(seen.isEmpty())

                // Observable key changed -> published once.
                gate.turn {
                    assertTrue(meta.set(MetaKey.THEME, "dark"))
                }
                assertEquals(1, seen.size)
                assertEquals(setOf(MetaKey.THEME), seen.last().metaChanges)

                // Writing the same observable value -> no change, nothing published.
                gate.turn {
                    assertFalse(meta.set(MetaKey.THEME, "dark"))
                }
                assertEquals(1, seen.size)
            }
        }
}
