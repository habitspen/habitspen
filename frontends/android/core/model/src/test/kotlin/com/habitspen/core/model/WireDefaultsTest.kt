package com.habitspen.core.model

import org.junit.jupiter.api.Assertions.assertEquals
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies wire defaults, normalization rules, and record invariants (03 §2.1–§2.3, §8).
 */
public class WireDefaultsTest {

    private val uuidRegex = Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$""")

    @Test
    public fun `normalizeSchedule sorts by start and keeps last duplicate`() {
        val d1 = LocalDate.of(2026, 1, 1)
        val d2 = LocalDate.of(2026, 2, 1)
        val raw = listOf(
            ScheduleSegment(d2, WeekdayMask.WEEKDAYS),
            ScheduleSegment(d1, WeekdayMask.WEEKENDS),
            ScheduleSegment(d2, WeekdayMask.EVERY_DAY),
        )
        val normalized = normalizeSchedule(raw)
        assertEquals(
            listOf(
                ScheduleSegment(d1, WeekdayMask.WEEKENDS),
                ScheduleSegment(d2, WeekdayMask.EVERY_DAY),
            ),
            normalized,
        )
        assertTrue(normalized.isNormalizedSchedule())
        assertTrue(emptyList<ScheduleSegment>().isNormalizedSchedule())
        assertEquals(emptyList<ScheduleSegment>(), normalizeSchedule(emptyList()))
        assertFalse(raw.isNormalizedSchedule())
        val duplicateStart = listOf(
            ScheduleSegment(d1, WeekdayMask.WEEKDAYS),
            ScheduleSegment(d1, WeekdayMask.WEEKENDS),
        )
        assertFalse(duplicateStart.isNormalizedSchedule())
    }

    @Test
    public fun `normalizeRoutineIds deduplicates in order and falls back to legacyFirst`() {
        assertEquals(
            listOf(RoutineId("a"), RoutineId("b")),
            normalizeRoutineIds(listOf("", "a", "b", "a", ""), "legacy"),
        )
        assertEquals(listOf(RoutineId("legacy")), normalizeRoutineIds(emptyList(), "legacy"))
        assertEquals(listOf(RoutineId("legacy")), normalizeRoutineIds(null, "legacy"))
        assertEquals(listOf(RoutineId("legacy")), normalizeRoutineIds(listOf(""), "legacy"))
        assertEquals(emptyList<RoutineId>(), normalizeRoutineIds(null, null))
        assertEquals(emptyList<RoutineId>(), normalizeRoutineIds(emptyList(), ""))
    }

    @Test
    public fun `enum wire parsers apply Flutter defaults`() {
        assertEquals(HabitKind.CHECK, HabitKind.fromWire("check"))
        assertEquals(HabitKind.PERCENT, HabitKind.fromWire("percent"))
        assertEquals(HabitKind.AVOID, HabitKind.fromWire("avoid"))
        assertEquals(HabitKind.CHECK, HabitKind.fromWire("other"))
        assertEquals(HabitKind.CHECK, HabitKind.fromWire(null))

        assertEquals(Importance.LOW, Importance.fromWire(1))
        assertEquals(Importance.MEDIUM, Importance.fromWire(2))
        assertEquals(Importance.HIGH, Importance.fromWire(3))
        assertEquals(Importance.MEDIUM, Importance.fromWire(0))
        assertEquals(Importance.MEDIUM, Importance.fromWire(4))
        assertEquals(Importance.MEDIUM, Importance.fromWire(null))

        assertEquals(TileSize.WIDE, TileSize.fromWire("wide"))
        assertEquals(TileSize.COMPACT, TileSize.fromWire("compact"))
        assertEquals(TileSize.COMPACT, TileSize.fromWire("WIDE"))
        assertEquals(TileSize.COMPACT, TileSize.fromWire(null))

        assertEquals(Mood.GREAT, Mood.fromWire("great"))
        assertEquals(Mood.ROUGH, Mood.fromWire("rough"))
        assertNull(Mood.fromWire("ecstatic"))
        assertNull(Mood.fromWire(null))

        assertEquals(PromptTopic.WIND_DOWN, PromptTopic.fromWire("wind_down"))
        assertNull(PromptTopic.fromWire("unknown"))
        assertNull(PromptTopic.fromWire(null))

        assertEquals(RoutineSound.MARIMBA, RoutineSound.fromWire("marimba"))
        assertEquals(RoutineSound.CHIME, RoutineSound.fromWire("bell"))
        assertEquals(RoutineSound.CHIME, RoutineSound.fromWire(null))

        assertEquals(RoutineVibration.LONG_WAVE, RoutineVibration.fromWire("long_wave"))
        assertEquals(RoutineVibration.PULSE, RoutineVibration.fromWire("buzz"))
        assertEquals(RoutineVibration.PULSE, RoutineVibration.fromWire(null))
    }

    @Test
    public fun `WeekdayMask enforces bounds and parses routine ring days`() {
        assertEquals(0, WeekdayMask.NONE.bits)
        assertEquals(31, WeekdayMask.WEEKDAYS.bits)
        assertEquals(96, WeekdayMask.WEEKENDS.bits)
        assertEquals(127, WeekdayMask.EVERY_DAY.bits)

        assertTrue(DayOfWeek.MONDAY in WeekdayMask.WEEKDAYS)
        assertFalse(DayOfWeek.SATURDAY in WeekdayMask.WEEKDAYS)
        assertEquals(setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), WeekdayMask.WEEKENDS.days)
        assertEquals(WeekdayMask.WEEKENDS, WeekdayMask.of(DayOfWeek.SUNDAY, DayOfWeek.SATURDAY))

        assertEquals(WeekdayMask.NONE, WeekdayMask.ringDaysFromWire(0))
        assertEquals(WeekdayMask.WEEKDAYS, WeekdayMask.ringDaysFromWire(31))
        assertEquals(WeekdayMask.EVERY_DAY, WeekdayMask.ringDaysFromWire(-1))
        assertEquals(WeekdayMask.EVERY_DAY, WeekdayMask.ringDaysFromWire(128))
        assertEquals(WeekdayMask.EVERY_DAY, WeekdayMask.ringDaysFromWire(null))

        assertFailsWith<IllegalArgumentException> { WeekdayMask(-1) }
        assertFailsWith<IllegalArgumentException> { WeekdayMask(128) }
    }

    @Test
    public fun `RoutineTime and JournalLink wire parsing handle edge cases`() {
        assertNull(RoutineTime.fromWire(start = null, end = "09:00"))
        assertNull(RoutineTime.fromWire(start = "bad", end = "09:00"))
        assertEquals(
            RoutineTime(start = LocalTime.of(7, 30), end = null),
            RoutineTime.fromWire(start = "07:30", end = null),
        )
        assertEquals(
            RoutineTime(start = LocalTime.of(7, 30), end = null),
            RoutineTime.fromWire(start = "07:30", end = "25:00"),
        )
        assertEquals(
            RoutineTime(start = LocalTime.of(22, 0), end = LocalTime.of(6, 0)),
            RoutineTime.fromWire(start = "22:00", end = "06:00"),
        )

        assertEquals(JournalLink.ToHabit(HabitId("h1")), JournalLink.fromWire(habitId = "h1", routineId = "r1"))
        assertEquals(JournalLink.ToRoutine(RoutineId("r1")), JournalLink.fromWire(habitId = null, routineId = "r1"))
        assertEquals(JournalLink.ToRoutine(RoutineId("r1")), JournalLink.fromWire(habitId = "", routineId = "r1"))
        assertNull(JournalLink.fromWire(habitId = "", routineId = ""))
        assertNull(JournalLink.fromWire(habitId = null, routineId = null))
    }

    @Test
    public fun `records validate invariants, defaults, and random UUIDs`() {
        val day = LocalDate.of(2026, 12, 22)
        val habit = Habit(
            id = HabitId.random(),
            name = "Read",
            kind = HabitKind.CHECK,
            startDate = day,
            schedule = emptyList(),
        )
        assertFalse(habit.isArchived)
        assertEquals(WeekdayMask.EVERY_DAY, habit.currentWeekdays)
        assertEquals(ColorKey.BLUE, habit.color)
        assertEquals(IconKey.AUTOMATIC, habit.icon)
        assertEquals(TileSize.COMPACT, habit.tileSize)

        val archived = habit.copy(
            archivedOn = day,
            schedule = listOf(ScheduleSegment(day, WeekdayMask.WEEKDAYS)),
            icon = IconKey("custom_future_icon"),
        )
        assertTrue(archived.isArchived)
        assertEquals(WeekdayMask.WEEKDAYS, archived.currentWeekdays)
        assertEquals("custom_future_icon", archived.icon.wire)

        assertFailsWith<IllegalArgumentException> {
            habit.copy(
                schedule = listOf(
                    ScheduleSegment(day, WeekdayMask.WEEKDAYS),
                    ScheduleSegment(day, WeekdayMask.WEEKENDS),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            habit.copy(routineIds = listOf(RoutineId("r1"), RoutineId("r1")))
        }

        val entry = Entry(habitId = habit.id, day = day, value = 100)
        assertEquals("", entry.note)
        assertFailsWith<IllegalArgumentException> { Entry(habitId = habit.id, day = day, value = -1) }
        assertFailsWith<IllegalArgumentException> { Entry(habitId = habit.id, day = day, value = 101) }
        assertTrue(uuidRegex.matches(habit.id.value))
    }

    @Test
    public fun `other records apply defaults and generate v4 UUIDs`() {
        val day = LocalDate.of(2026, 12, 22)
        val routine = Routine(id = RoutineId.random(), name = "Morning")
        assertEquals(ColorKey.GRAY, routine.color)
        assertEquals(RoutineSound.CHIME, routine.sound)
        assertEquals(RoutineVibration.PULSE, routine.vibration)

        val group = Group(id = GroupId.random(), name = "Health")
        val dayNote = DayNote(day = day, note = "Good day")
        val journal = Journal(id = JournalId.random(), name = "Journal")
        val journalEntry = JournalEntry(
            id = JournalEntryId.random(),
            journalId = journal.id,
            day = day,
            entryAt = Instant.parse("2026-12-22T10:00:00Z"),
            body = "Wrote a note",
        )
        val prompt = JournalPrompt(id = PromptId.random(), text = "What helped today?")

        assertEquals(0, group.position)
        assertEquals("Good day", dayNote.note)
        assertEquals(PaletteColor.ORANGE, journal.color)
        assertEquals("", journalEntry.title)
        assertEquals(0, prompt.position)

        assertTrue(uuidRegex.matches(routine.id.value))
        assertTrue(uuidRegex.matches(group.id.value))
        assertTrue(uuidRegex.matches(journal.id.value))
        assertTrue(uuidRegex.matches(journalEntry.id.value))
        assertTrue(uuidRegex.matches(prompt.id.value))
    }
}
