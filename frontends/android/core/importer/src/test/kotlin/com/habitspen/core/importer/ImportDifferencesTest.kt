package com.habitspen.core.importer

import com.habitspen.core.model.BackupRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Where this app knowingly reads a file differently from today's (04b §8). */
public class ImportDifferencesTest {

    private fun Imported.entries() = sink.rows(BackupTable.JOURNAL_ENTRIES)
        .map { (it as BackupRecord.OfJournalEntry).value }

    private fun Imported.skipped(): Int = assertIs<ImportRead.Complete>(read).skippedRows

    @Test
    public fun `days that don't exist or haven't come yet are skipped`() {
        val rows = listOf("2026-02-30", "1999-12-31", "2026-12-26", "2026-12-25")
        val file = importText("date,body\n" + rows.joinToString("") { "$it,text\n" })
        assertEquals(expected = 3, actual = file.skipped())
        assertEquals(expected = listOf("2026-12-25"), actual = file.entries().map { it.day.toString() })
        val habits = importText(listOf("date,habit", "2026-02-30,Read", "2026-12-01,Read").joinToString("\n"))
        assertEquals(expected = 1, actual = habits.skipped())
    }

    @Test
    public fun `a cut never splits a character`() {
        val file = importText("date,title,body\n2026-12-01,${"a".repeat(119)}😀b,text\n")
        assertEquals(expected = "a".repeat(119) + "😀", actual = file.entries().single().title)
    }

    @Test
    public fun `at most ten tags, with every leading hash gone`() {
        val tags = (1..12).joinToString(" ") { "##tag$it" }
        val file = importText("date,body,tags\n2026-12-01,text,$tags\n")
        assertEquals(expected = (1..10).map { "tag$it" }, actual = file.entries().single().tags)
    }
}
