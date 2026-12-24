package com.habitspen.core.importer

import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.Mood
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import java.time.Instant
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

private const val BOM = "\uFEFF"
private val DAY: LocalDate = LocalDate.of(2026, 12, 1)

/** A spreadsheet file is written as today's app writes it (04b §4). */
public class CsvExportTest {

    @Test
    public fun `a cell a spreadsheet would run as a formula is held back`() {
        val out = StringBuilder()
        CsvWriter(out).line(listOf("=cmd", "+note", "@title", "-body", "\tt", "plain", ""))
        assertEquals(expected = "'=cmd,'+note,'@title,'-body,'\tt,plain,\r\n", actual = out.toString())
    }

    @Test
    public fun `commas, quotes and line breaks are quoted`() {
        val out = StringBuilder()
        CsvWriter(out).header(listOf("a,b", "say \"hi\"", "two\nlines", "\rfirst"))
        val quote = "\""
        val cells = listOf("a,b", "say $quote${quote}hi$quote$quote", "two\nlines", "'\rfirst")
        val written = BOM + cells.joinToString(",") { "$quote$it$quote" } + "\r\n"
        assertEquals(expected = written, actual = out.toString())
    }

    @Test
    public fun `the habits log names its habit, Routines and Group`() {
        val morning = Routine(id = RoutineId("r1"), name = "Morning")
        val evening = Routine(id = RoutineId("r2"), name = "Evening")
        val group = Group(id = GroupId("g"), name = "Health")
        val habit = Habit(
            id = HabitId("h"),
            name = "Read",
            kind = HabitKind.PERCENT,
            startDate = DAY,
            schedule = emptyList(),
            routineIds = listOf(morning.id, RoutineId("gone"), evening.id),
            groupId = group.id,
        )
        val out = StringBuilder()
        val csv = HabitsCsv(out, habits = listOf(habit), routines = listOf(morning, evening), groups = listOf(group))
        csv.add(Entry(habitId = habit.id, day = DAY, value = 40, note = "half"))
        csv.add(Entry(habitId = HabitId("gone"), day = DAY, value = 100))
        val written = "${BOM}date,habit,routine,kind,value,note,group\r\n" +
            "2026-12-01,Read,Morning; Evening,percent,40,half,Health\r\n"
        assertEquals(expected = written, actual = out.toString())
    }

    @Test
    public fun `the journal names its journal, or says Journal`() {
        val out = StringBuilder()
        val csv = JournalCsv(out, journalNames = mapOf(JournalId("j") to "Work"))
        val entry = JournalEntry(
            id = JournalEntryId("e"),
            journalId = JournalId("j"),
            day = DAY,
            entryAt = Instant.EPOCH,
            body = "Body",
            title = "Title",
            mood = Mood.GOOD,
            tags = listOf("run", "swim"),
        )
        csv.add(entry)
        csv.add(entry.copy(journalId = null, mood = null, tags = emptyList()))
        val lines = listOf(
            "date,journal,title,body,mood,tags",
            "2026-12-01,Work,Title,Body,good,\"run, swim\"",
            "2026-12-01,Journal,Title,Body,,",
        )
        val written = BOM + lines.joinToString("") { "$it\r\n" }
        assertEquals(expected = written, actual = out.toString())
    }
}
