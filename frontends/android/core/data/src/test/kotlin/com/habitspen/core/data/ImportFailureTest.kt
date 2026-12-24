package com.habitspen.core.data

import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** An import is all or nothing: a failure after the last row changes nothing (04b §6). */
public class ImportFailureTest {

    @Test
    public fun `a failure just before the end leaves every record as it was`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var isFailing = false
        val hooks = BackupHooks(beforeImportCommit = { check(!isFailing) { "Stopped" } })
        val folder = Files.createTempDirectory("habitspen-stage-").toFile()
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val store = openStore(
                db = temp.db,
                writer = dispatcher,
                clock = backupClock(),
                backupFiles = testBackupFiles(dispatcher, folder = folder),
                backupHooks = hooks,
            )
            try {
                store.becomeGuest()
                store.addTestHabit("Keep")
                val before = store.savedText()
                for (mode in ImportMode.entries) {
                    isFailing = true
                    val picked = store.picked(HABITS_CSV)
                    assertFailsWith<IllegalStateException>("$mode") { store.backups.apply(picked, mode) }
                    assertEquals(before, store.savedText(), "$mode")
                }
                // The file is still there to be tried again.
                isFailing = false
                val again = store.picked(HABITS_CSV)
                assertIs<WriteResult.Saved<Unit>>(store.backups.apply(again, ImportMode.MERGE))
            } finally {
                store.close()
                folder.deleteRecursively()
            }
        }
    }
}
