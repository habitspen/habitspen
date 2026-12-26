package com.habitspen.core.data

import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.toRow
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val MB = 1024L * 1024L
private const val EMPTY_FILE = """{"format":"habits-pen-backup","version":2}"""

private fun groupsFile(groups: Int): String {
    val rows = List(groups) {
        val id = "00000000-0000-4000-8000-${it.toString().padStart(length = 12, padChar = '0')}"
        """{"id":"$id","name":"Group $it","updated_at":1790000000000}"""
    }
    return """{"format":"habits-pen-backup","version":2,"groups":[${rows.joinToString(",")}]}"""
}

/** Saving and restoring a backup around what else is on the phone (GU-06, GU-07, 04b §2, §3.3). */
public class BackupRestoreTest {

    @Test
    public fun `what the store wrote comes back on an empty phone, and saves to the same file`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var saved = ""
        withStore(dispatcher, backupClock()) { store, _ ->
            store.startGuest().saved()
            val habit = store.addTestHabit("Read")
            store.routines.add(NewRoutine(name = "Morning"), setOf(habit.id)).saved()
            val work = store.journal.addJournal("Work").saved()
            store.journal.addEntry(
                NewJournalEntry(
                    day = LocalDate.of(2026, 12, 20),
                    body = "Some **words** #focus",
                    title = "A day",
                    journal = work.id,
                    mood = Mood.GOOD,
                    link = JournalLink.ToHabit(habit.id),
                ),
            ).saved()
            store.journal.addPrompt("What went well?").saved()
            saved = store.savedText()
        }
        withGuestStore(dispatcher) { store, _ ->
            store.restore(saved)
            assertEquals(saved, store.savedText())
            assertEquals(1, store.requireSnapshot().habits.size)
            assertEquals(2, store.requireSnapshot().journals.size)
        }
    }

    @Test
    public fun `a restore replaces the data, keeps the settings and forgets the server`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withGuestStore(dispatcher) { store, _ ->
            store.addTestHabit("Old")
            store.applyTurn {
                meta.set(MetaKey.CURSOR, "7")
                meta.set(MetaKey.DATABASE_ID, "server")
                meta.set(MetaKey.FRESH_START, "1")
                meta.set(MetaKey.THEME, "dark")
            }
            store.restore(EMPTY_FILE)
            val snapshot = store.requireSnapshot()
            assertEquals(emptyList<Any>(), snapshot.habits)
            assertTrue(snapshot.journals.single().isMain)
            assertEquals(MADE_JOURNAL, snapshot.journals.single().id.value)
            store.applyTurn {
                assertNull(reads.meta(MetaKey.CURSOR))
                assertNull(reads.meta(MetaKey.DATABASE_ID))
                assertNull(reads.meta(MetaKey.FRESH_START))
                assertEquals("dark", reads.meta(MetaKey.THEME))
                assertEquals(MODE_GUEST, reads.meta(MetaKey.MODE))
            }
        }
    }

    @Test
    public fun `a file over the limits says so and still restores`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withGuestStore(dispatcher) { store, _ ->
            val atLimit = store.stage(source(groupsFile(128)))
            assertFalse(atLimit.overLimits)
            val over = store.stage(source(groupsFile(129)))
            assertTrue(over.overLimits)
            assertEquals(129, over.counts.groups)
            assertIs<WriteResult.Saved<Unit>>(store.backups.restore(over))
            assertEquals(129, store.requireSnapshot().groups.size)
        }
    }

    @Test
    public fun `a habit of a group the file doesn't hold comes back ungrouped`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val habit = """{"id":"00000000-0000-4000-8000-000000000003","name":"Read","kind":"check",""" +
            """"group_id":"00000000-0000-4000-8000-000000000099","start_date":"2026-01-05",""" +
            """"schedule":[{"start":"2026-01-05","weekdays":127}],"updated_at":1790000000000}"""
        withGuestStore(dispatcher) { store, _ ->
            store.restore("""{"format":"habits-pen-backup","version":2,"habits":[$habit]}""")
            assertNull(store.requireSnapshot().habits.single().groupId)
        }
    }

    @Test
    public fun `only the latest pick can be restored, and a closed one is gone`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withGuestStore(dispatcher) { store, _ ->
            val first = store.stage(source(EMPTY_FILE))
            val second = store.stage(source(EMPTY_FILE))
            assertEquals(WriteResult.Gone, store.backups.restore(first))
            store.backups.discard(first)
            store.backups.discard(second)
            assertEquals(WriteResult.Gone, store.backups.restore(second))
        }
    }

    @Test
    public fun `only a guest restores a file`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, backupClock()) { store, _ ->
            val picked = store.stage(source(EMPTY_FILE))
            assertFailsWith<IllegalStateException> { store.backups.restore(picked) }
        }
    }

    @Test
    public fun `a file is refused when the phone has no room to open it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var free = 10 * MB
        val folder = Files.createTempDirectory("habitspen-room-").toFile()
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val files = testBackupFiles(dispatcher, folder = folder, freeBytes = { free })
            val store = openStore(db = temp.db, writer = dispatcher, clock = backupClock(), backupFiles = files)
            try {
                val sized = store.backups.stageBackup(source(EMPTY_FILE.toByteArray(), size = 2 * MB))
                assertEquals(StageResult.Refused(FileProblem.NoRoom(neededMb = 24)), sized)
                // The size not known: the room is looked at every thousand rows.
                val unknown = store.backups.stageBackup(source(groupsFile(1_200).toByteArray(), size = null))
                assertEquals(StageResult.Refused(FileProblem.NoRoom(neededMb = 20)), unknown)
                free = 100 * MB
                assertIs<StageResult.Ready>(store.backups.stageBackup(source(groupsFile(1_200).toByteArray(), null)))
            } finally {
                store.close()
                folder.deleteRecursively()
            }
        }
    }

    @Test
    public fun `a source that stops giving the file leaves nothing behind`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val broken = FileSource(sizeBytes = null) {
            object : InputStream() {
                override fun read(): Int = throw IOException("The drive went away")
            }
        }
        val folder = Files.createTempDirectory("habitspen-source-").toFile()
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val files = testBackupFiles(dispatcher, folder = folder)
            val store = openStore(db = temp.db, writer = dispatcher, clock = backupClock(), backupFiles = files)
            try {
                assertEquals(StageResult.Refused(FileProblem.SourceFailed), store.backups.stageBackup(broken))
                assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
            } finally {
                store.close()
                folder.deleteRecursively()
            }
        }
    }

    @Test
    public fun `saving reports what went out, and a stream that stops`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withGuestStore(dispatcher) { store, temp ->
            store.addTestHabit("Read")
            val file = File(temp.directory, "out.json")
            val written = file.outputStream().use { assertIs<FileResult.Written>(store.backups.save(it)) }
            val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            assertEquals(file.length(), written.bytes)
            assertEquals(digest.joinToString("") { "%02x".format(it) }, written.sha256)
            val stops = object : OutputStream() {
                override fun write(byte: Int): Unit = throw IOException("No more")
            }
            assertEquals(FileResult.Failed(storageFull = false), store.backups.save(stops))
        }
    }

    @Test
    public fun `a stored record that couldn't be read back stops the save and is named`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val name = "n".repeat(101)
        withGuestStore(dispatcher) { store, _ ->
            val habit = store.addTestHabit("Read")
            store.gate.turn { habits.put(row = habit.toRow().copy(name = name), dirty = true) }
            val result = store.backups.save(OutputStream.nullOutputStream())
            assertEquals(FileResult.BrokenRow(where = name), result)
        }
    }
}
