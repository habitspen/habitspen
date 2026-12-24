package com.habitspen.core.importer

import com.habitspen.core.testing.SharedFiles
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** The files both apps are held to (`shared/import-cases/`, 04b §6). */
public class ImportCasesTest {

    private fun imported(name: String): Imported =
        importBytes(Files.readAllBytes(SharedFiles.sharedFile("import-cases/$name")))

    private fun Imported.count(table: BackupTable): Int = sink.rows(table).size

    @Test
    public fun `a Habits Pen JSON file`() {
        val file = imported("habits-pen-v2.json")
        assertEquals(expected = "Habits Pen JSON", actual = assertIs<ImportRead.Complete>(file.read).label)
        val counts = listOf(BackupTable.ROUTINES, BackupTable.HABITS, BackupTable.ENTRIES, BackupTable.JOURNAL_ENTRIES)
        assertEquals(expected = listOf(1, 1, 1, 1), actual = counts.map { file.count(it) })
    }

    @Test
    public fun `a habits CSV file`() {
        val file = imported("habits-sample.csv")
        assertEquals(expected = "Habits CSV", actual = assertIs<ImportRead.Complete>(file.read).label)
        val counts = listOf(BackupTable.ROUTINES, BackupTable.HABITS, BackupTable.ENTRIES)
        assertEquals(expected = listOf(1, 2, 3), actual = counts.map { file.count(it) })
    }

    @Test
    public fun `a journal CSV file`() {
        val file = imported("journal-sample.csv")
        assertEquals(expected = "Journal CSV", actual = assertIs<ImportRead.Complete>(file.read).label)
        val counts = listOf(BackupTable.JOURNALS, BackupTable.JOURNAL_ENTRIES)
        assertEquals(expected = listOf(1, 2), actual = counts.map { file.count(it) })
    }
}
