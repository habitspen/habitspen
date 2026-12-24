package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The reader and writer against today's app's answers, without a database (04b §6). */
public class BackupReadWriteTest {

    // Refused only by what needs the whole file: the stage looks at these, not the reader.
    private val linkRules = setOf(
        "a percent on a check habit",
        "a log of no habit",
        "two main journals",
        "no main journal",
        "an unknown routine",
        "an unknown journal",
        "an unknown habit of an entry",
    )

    private fun written(sink: ListSink, exportedAt: String): String {
        val out = StringBuilder()
        val writer = BackupWriter(out, ANSWER_MOMENT)
        writer.start(exportedAt)
        for (table in BackupTable.entries) {
            writer.beginTable(table)
            for (row in sink.rows(table)) assertTrue(writer.add(row), row.toString())
            writer.endTable()
        }
        writer.finish()
        return out.toString()
    }

    @Test
    public fun `what today's app wrote is read and written back character for character`() {
        for (case in backupAnswers("files")) {
            val file = case.textOf("written")
            val sink = ListSink()
            assertEquals(BackupRead.Complete, read(file, sink), case.textOf("name"))
            val exportedAt = file.substringAfter(""""exported_at": """").substringBefore('"')
            assertEquals(file, written(sink, exportedAt), case.textOf("name"))
        }
    }

    @Test
    public fun `every file today's app takes is read`() {
        for (case in backupAnswers("files")) {
            assertEquals(BackupRead.Complete, read(case.textOf("file")), case.textOf("name"))
        }
    }

    @Test
    public fun `every row today's app refuses is refused`() {
        val cases = backupAnswers("refused")
        for (case in cases) {
            val name = case.textOf("name")
            val expected = if (name in linkRules) BackupRead.Complete else BackupRead.Unreadable
            assertEquals(expected, read(case.textOf("file")), name)
        }
        assertTrue(cases.map { it.textOf("name") }.containsAll(linkRules))
    }

    @Test
    public fun `a record that couldn't be read back is not written`() {
        val sink = ListSink()
        read(backupAnswers("files").first { it.textOf("name") == "one of everything" }.textOf("written"), sink)
        val habit = sink.rows(BackupTable.HABITS).filterIsInstance<BackupRecord.OfHabit>().first().value
        val out = StringBuilder()
        val writer = BackupWriter(out, ANSWER_MOMENT)
        writer.start("2026-12-24T09:30:00+00:00")
        writer.beginTable(BackupTable.HABITS)
        assertFalse(writer.add(BackupRecord.OfHabit(habit.copy(name = "x".repeat(101)))))
    }

    @Test
    public fun `what points at something not written is cleared or left out`() {
        val sink = ListSink()
        read(backupAnswers("files").first { it.textOf("name") == "one of everything" }.textOf("written"), sink)
        val out = StringBuilder()
        val writer = BackupWriter(out, ANSWER_MOMENT)
        writer.start("2026-12-24T09:30:00+00:00")
        // No routines, groups or habits: only their logs and links are left to see to.
        for (table in listOf(BackupTable.HABITS, BackupTable.ENTRIES)) {
            writer.beginTable(table)
            if (table == BackupTable.ENTRIES) {
                for (row in sink.rows(table)) assertTrue(writer.add(row))
            }
            writer.endTable()
        }
        for (table in listOf(BackupTable.JOURNALS, BackupTable.JOURNAL_ENTRIES)) {
            writer.beginTable(table)
            for (row in sink.rows(table)) assertTrue(writer.add(row))
            writer.endTable()
        }
        writer.finish()
        val file = out.toString()
        assertTrue(""""entries": []""" in file)
        assertFalse(""""habit_id": "0""" in file)
        assertFalse(""""category_id": "0""" in file)
    }
}
