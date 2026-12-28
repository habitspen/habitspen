package com.habitspen.core.database

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.compareCodePoints
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertSame

/**
 * Verifies canonical snapshot read orders (`position, name, id`, `is_main DESC`, SQLite `BINARY`
 * order matching `compareCodePoints`) and non-throwing row mappers (04 §4). Parity: SY-01, SY-07.
 */
public class HabitOrderTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 22)

    @Test
    public fun `a snapshot keeps one string per shared routine id`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val shared = listOf(RoutineId("morning"))
            temp.gate(writer = dispatcher).turn {
                val run = habit(id = "a", name = "Run", position = 0)
                val read = habit(id = "b", name = "Read", position = 1)
                habits.put(run.copy(routineIds = shared), dirty = true)
                habits.put(read.copy(routineIds = shared), dirty = true)
            }
            val ids = temp.db.readOnReader { habits().items.map { it.routineIds.single().value } }
            assertSame(expected = ids.first(), actual = ids.last())
        }
    }

    @Test
    public fun `habits, routines, groups, journals, and prompts load in exact 04 §4 order`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val gate = temp.gate(writer = dispatcher)
            // U+FF01 (fullwidth '!') sorts BEFORE U+1F600 (emoji) in UTF-8/BINARY & compareCodePoints,
            // whereas UTF-16 String.compareTo puts surrogate pairs before U+E000..U+FFFF.
            val fullwidth = "\uFF01"
            val emoji = "\uD83D\uDE00"
            assertTrueOrder(first = fullwidth, second = emoji)

            gate.turn {
                // Habits with ties on position and name, plus UTF-8 code-point ordering and a deleted row.
                habits.put(habit(id = "h-z", name = "Alpha", position = 1), dirty = true)
                habits.put(habit(id = "h-a", name = "Alpha", position = 1), dirty = true)
                habits.put(habit(id = "h-emoji", name = emoji, position = 0), dirty = true)
                habits.put(habit(id = "h-fw", name = fullwidth, position = 0), dirty = true)
                habits.put(HabitRow.deletion(HabitId("h-del"), HabitKind.CHECK, day, updatedAt = 5L), dirty = true)

                // Routines with tie on position and name.
                routines.put(Routine(id = RoutineId("r-2"), name = "Same", position = 0), dirty = true)
                routines.put(Routine(id = RoutineId("r-1"), name = "Same", position = 0), dirty = true)
                routines.put(RoutineRow.deletion(RoutineId("r-del"), updatedAt = 5L), dirty = true)

                // Groups with tie on position and name.
                groups.put(Group(id = GroupId("g-2"), name = "Health", position = 0), dirty = true)
                groups.put(Group(id = GroupId("g-1"), name = "Health", position = 0), dirty = true)

                // Journals: main always first even with higher position.
                journals.put(
                    Journal(id = JournalId("j-other"), name = "Alpha", isMain = false, position = 0),
                    dirty = true,
                )
                journals.put(
                    Journal(id = JournalId("j-main"), name = "Zebra", isMain = true, position = 9),
                    dirty = true,
                )

                // Prompts: position, text, id.
                journalPrompts.put(JournalPrompt(id = PromptId("p-2"), text = "Same", position = 0), dirty = true)
                journalPrompts.put(JournalPrompt(id = PromptId("p-1"), text = "Same", position = 0), dirty = true)
            }

            val loaded = temp.db.readOnReader {
                OrderCheck(
                    habitIds = habits().items.map { it.id.value },
                    routineIds = routines().map { it.id.value },
                    groupIds = groups().map { it.id.value },
                    journalIds = journals().map { it.id.value },
                    promptIds = prompts().map { it.id.value },
                )
            }

            assertEquals(listOf("h-fw", "h-emoji", "h-a", "h-z"), loaded.habitIds)
            assertEquals(listOf("r-1", "r-2"), loaded.routineIds)
            assertEquals(listOf("g-1", "g-2"), loaded.groupIds)
            assertEquals(listOf("j-main", "j-other"), loaded.journalIds)
            assertEquals(listOf("p-1", "p-2"), loaded.promptIds)
        }
    }

    @Test
    public fun `mappers skip invalid habit and entry dates and recover impossible journal entry day`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            val gate = temp.gate(writer = dispatcher)
            val entryInstant = Instant.parse("2026-03-02T09:15:00Z")

            gate.turn {
                habits.put(habit(id = "h-valid", name = "Valid", position = 0), dirty = true)
                habits.put(
                    HabitRow(id = "h-bad-date", name = "Bad", startDate = "2026-02-30", updatedAt = 1L),
                    dirty = true,
                )
                entries.put(
                    EntryRow(habitId = "h-valid", day = "2026-12-22", value = 100, note = "ok", updatedAt = 1L),
                    dirty = true,
                )
                entries.put(
                    EntryRow(habitId = "h-valid", day = "2026-02-30", value = 100, note = "bad", updatedAt = 1L),
                    dirty = true,
                )
                journalEntries.put(
                    JournalEntryRow(
                        id = "je-csv",
                        day = "2026-02-30",
                        entryAt = entryInstant.toEpochMilli(),
                        title = "Imported",
                        body = "Keep my words",
                        mood = "good",
                        tags = """["#Morning", "focus"]""",
                        habitId = "h-valid",
                        updatedAt = 1L,
                    ),
                    dirty = true,
                )
                dayNotes.put(DayNote(day = day, note = "Sunny", updatedAt = 1L), dirty = true)
            }

            val habitsLoaded = temp.db.readOnReader { habits() }
            assertEquals(listOf(HabitId("h-valid")), habitsLoaded.items.map { it.id })
            assertEquals(1, habitsLoaded.skippedRows)

            val valuesLoaded = temp.db.readOnReader { entryValues() }
            assertEquals(1, valuesLoaded.items.size)
            assertEquals(1, valuesLoaded.skippedRows)

            val recoveredJournalEntry = temp.db.readOnReader { journalEntry(JournalEntryId("je-csv")) }
            assertEquals(LocalDate.of(2026, 3, 2), recoveredJournalEntry?.day)
            assertEquals(Mood.GOOD, recoveredJournalEntry?.mood)
            assertEquals(listOf("morning", "focus"), recoveredJournalEntry?.tags)
            assertEquals(JournalLink.ToHabit(HabitId("h-valid")), recoveredJournalEntry?.link)
            assertEquals("Sunny", temp.db.dayNote(day)?.note)
        }
    }

    @Test
    public fun `habit and routine round-trip preserves all fields and skips deletions`() {
        val routine = Routine(
            id = RoutineId("r-full"),
            name = "Evening",
            color = ColorKey.VIOLET,
            position = 2,
            time = RoutineTime(start = LocalTime.of(21, 0), end = LocalTime.of(22, 30)),
            icon = IconKey("moon"),
            ringDays = WeekdayMask.WEEKDAYS,
            sound = RoutineSound.MARIMBA,
            vibration = RoutineVibration.HEARTBEAT,
            updatedAt = 99L,
        )
        assertEquals(routine, routine.toRow().toRoutine())
        assertNull(RoutineRow.deletion(routine.id, 100L).toRoutine())

        val fullHabit = Habit(
            id = HabitId("h-full"),
            name = "Read",
            kind = HabitKind.PERCENT,
            startDate = day,
            schedule = listOf(ScheduleSegment(day, WeekdayMask.WEEKDAYS)),
            routineIds = listOf(RoutineId("r1"), RoutineId("r2")),
            groupId = GroupId("g1"),
            description = "20 pages",
            importance = Importance.HIGH,
            reminderTime = LocalTime.of(20, 15),
            color = ColorKey.AQUA,
            icon = IconKey("book"),
            tileSize = TileSize.WIDE,
            position = 3,
            archivedOn = day.plusDays(1),
            updatedAt = 88L,
        )
        assertEquals(fullHabit, fullHabit.toRow().toHabit())
        assertNull(HabitRow.deletion(fullHabit.id, fullHabit.kind, day, 89L).toHabit())
    }

    @Test
    public fun `journal, prompt, and day note round-trip preserves all fields and skips deletions`() {
        val journal = Journal(
            id = JournalId("j-full"),
            name = "Work",
            color = PaletteColor.GREEN,
            isMain = false,
            position = 1,
            updatedAt = 77L,
        )
        assertEquals(journal, journal.toRow().toJournal())
        assertNull(JournalRow.deletion(journal.id, 78L).toJournal())

        val journalEntry = JournalEntry(
            id = JournalEntryId("je-full"),
            journalId = journal.id,
            day = day,
            entryAt = Instant.ofEpochMilli(1_700_000_000_000L),
            body = "Body text",
            title = "Title",
            mood = Mood.GREAT,
            tags = listOf("win", "focus"),
            link = JournalLink.ToRoutine(RoutineId("r-full")),
            promptText = "Prompt?",
            sourceLabel = "Added via MCP",
            updatedAt = 66L,
        )
        assertEquals(journalEntry, journalEntry.toRow().toJournalEntry())
        assertNull(JournalEntryRow.deletion(journalEntry.id, day, journalEntry.entryAt, 67L).toJournalEntry())

        val prompt = JournalPrompt(id = PromptId("p-full"), text = "Reflect", position = 4, updatedAt = 55L)
        assertEquals(prompt, prompt.toRow().toJournalPrompt())
        assertNull(JournalPromptRow.deletion(prompt.id, 56L).toJournalPrompt())

        val dayNote = DayNote(day = day, note = "Note", updatedAt = 44L)
        assertEquals(dayNote, dayNote.toRow().toDayNote())
        assertNull(DayNoteRow.deletion(day, 45L).toDayNote())
    }

    private fun habit(id: String, name: String, position: Int): Habit = Habit(
        id = HabitId(id),
        name = name,
        kind = HabitKind.CHECK,
        startDate = day,
        schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
        position = position,
        updatedAt = 10L,
    )

    private fun assertTrueOrder(first: String, second: String) {
        check(compareCodePoints(a = first, b = second) < 0) {
            "Expected $first to sort before $second in code-point order"
        }
    }

    private data class OrderCheck(
        val habitIds: List<String>,
        val routineIds: List<String>,
        val groupIds: List<String>,
        val journalIds: List<String>,
        val promptIds: List<String>,
    )
}
