package com.habitspen.core.data

import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val GOOD = """{"format":"habits-pen-backup","version":2}"""

/** A file read for the person's answer never stays on the phone (04b §6). */
public class StageCleanupTest {

    private fun left(folder: File): List<String> = folder.list().orEmpty().toList()

    @Test
    public fun `the stage goes when it is restored, closed, refused, wiped or found at start`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val folder = Files.createTempDirectory("habitspen-stage-").toFile()
        // Left by a process that was stopped.
        File(folder, "stage.db").writeText("left over")
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val files = testBackupFiles(dispatcher, folder = folder)
            val store = openStore(db = temp.db, writer = dispatcher, clock = backupClock(), backupFiles = files)
            try {
                testScheduler.advanceUntilIdle()
                assertEquals(emptyList<String>(), left(folder), "at start")
                store.becomeGuest()

                val picked = store.stage(source(GOOD))
                assertTrue(left(folder).isNotEmpty())
                store.backups.discard(picked)
                assertEquals(emptyList<String>(), left(folder), "closed")

                assertIs<WriteResult.Saved<Unit>>(store.backups.restore(store.stage(source(GOOD))))
                assertEquals(emptyList<String>(), left(folder), "restored")

                assertIs<StageResult.Refused>(store.backups.stageBackup(source("[]")))
                assertEquals(emptyList<String>(), left(folder), "refused")

                store.stage(source(GOOD))
                assertIs<WriteResult.Saved<Unit>>(store.wipe(WipeReason.DELETE_GUEST_DATA))
                assertFalse(folder.exists(), "wiped")
            } finally {
                store.close()
                folder.deleteRecursively()
            }
        }
    }
}
