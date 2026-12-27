package com.habitspen.feature.settings.data

import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** *Saved* is said only of a file that holds what was written (GU-06, 04b §2). */
class BackupSaveTest {

    private fun GuestPhone.work() = FileWork(store, storage.documents, io)

    @Test
    fun `a file that reads back as written is saved`() = onGuestPhone {
        addHabit("Read")

        assertEquals(expected = SaveOutcome.SAVED, actual = work().save("backup", Pick.SAVE_BACKUP))

        assertTrue(storage.files.getValue("backup").decodeToString().contains(""""name": "Read""""))
        assertContentEquals(expected = emptyList(), actual = storage.deleted)
    }

    @Test
    fun `a storage app that drops the last bytes is not believed`() = onGuestPhone {
        storage.dropsBytes = 3

        assertEquals(expected = SaveOutcome.FAILED, actual = work().save("backup", Pick.SAVE_BACKUP))

        assertContentEquals(expected = listOf("backup"), actual = storage.deleted)
    }

    @Test
    fun `a file that cannot be read back is kept and called unchecked`() = onGuestPhone {
        storage.isUnreadable = true

        assertEquals(expected = SaveOutcome.UNCHECKED, actual = work().save("backup", Pick.SAVE_BACKUP))

        assertTrue("backup" in storage.files)
        assertContentEquals(expected = emptyList(), actual = storage.deleted)
    }

    @Test
    fun `a full disk leaves no half file`() = onGuestPhone {
        storage.isFull = true

        assertEquals(expected = SaveOutcome.FAILED, actual = work().save("backup", Pick.SAVE_BACKUP))

        assertContentEquals(expected = listOf("backup"), actual = storage.deleted)
    }

    @Test
    fun `a storage app that refuses to write is a failed save`() = onGuestPhone {
        storage.refusesWriting = true

        assertEquals(expected = SaveOutcome.FAILED, actual = work().save("backup", Pick.SAVE_BACKUP))
    }

    @Test
    fun `the two CSV files are written and read back the same way`() = onGuestPhone {
        addHabit("Read")

        assertEquals(expected = SaveOutcome.SAVED, actual = work().save("habits", Pick.SAVE_HABITS))
        assertEquals(expected = SaveOutcome.SAVED, actual = work().save("journal", Pick.SAVE_JOURNAL))

        assertTrue(storage.files.getValue("habits").decodeToString().startsWith("\uFEFFdate,habit,"))
        assertTrue(storage.files.getValue("journal").decodeToString().startsWith("\uFEFFdate,journal,"))
    }
}
