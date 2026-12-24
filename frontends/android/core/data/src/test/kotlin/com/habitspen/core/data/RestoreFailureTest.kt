package com.habitspen.core.data

import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** A restore is all or nothing: a failure after the last row changes nothing (04b §6). */
public class RestoreFailureTest {

    @Test
    public fun `a failure just before the end leaves every record as it was`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var failure: RuntimeException? = null
        val hooks = BackupHooks(beforeRestoreCommit = { failure?.let { throw it } })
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
                val other = """{"format":"habits-pen-backup","version":2}"""

                // SQLite itself fails: the staged file is not a database any more.
                val spoiled = store.stage(source(other))
                File(folder, "stage-${spoiled.id}.db").writeText("not a database")
                assertIs<WriteResult.Failed>(store.backups.restore(spoiled))
                assertEquals(before, store.savedText())

                failure = IllegalStateException("Stopped")
                val picked = store.stage(source(other))
                assertFailsWith<IllegalStateException> { store.backups.restore(picked) }
                assertEquals(before, store.savedText())

                // The stage was let go each time: the next restore works.
                failure = null
                store.restore(other)
                assertEquals(emptyList<Any>(), store.requireSnapshot().habits)
            } finally {
                store.close()
                folder.deleteRecursively()
            }
        }
    }
}
