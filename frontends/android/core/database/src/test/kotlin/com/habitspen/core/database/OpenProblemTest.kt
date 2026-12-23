package com.habitspen.core.database

import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Verifies H2 (refused files stay byte-identical), 04 §5.1 open failures, and 04 §2 reader
 * write/checkpoint refusal. Parity: SY-01, H2.
 */
public class OpenProblemTest {

    /** SY-01. A busy checkpoint returns a status row, even when SQLite throws nothing. */
    @Test
    public fun `blocked truncate cannot report that wipe cleanup succeeded`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(dispatcher).use { temp ->
            val gate = temp.gate()
            val reader = BundledSQLiteDriver().open(temp.file.path, SQLITE_OPEN_READWRITE)
            try {
                reader.prepare("BEGIN").use { it.step() }
                reader.prepare("SELECT count(*) FROM meta").use { it.step() }
                gate.turn { meta.set(MetaKey.VACUUM_AFTER_WIPE, "1") }
                gate.withoutTransaction {
                    temp.db.activeWriterCache.execOneShot { it.prepare("PRAGMA busy_timeout = 0") }
                }
                val results = gate.exclusive { listOf(checkpointTruncate(), checkpointAndVacuum()) }
                assertTrue(temp.walFile.length() > 0)
                assertEquals(listOf(OpenProblem.Io, OpenProblem.Io), results)
            } finally {
                reader.close()
            }
            assertEquals(null, gate.exclusive { checkpointAndVacuum() })
            assertEquals(0L, temp.walFile.length())
        }
    }

    @Test
    public fun `random bytes fail with Corrupt and keep file byte-identical`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val garbage = ByteArray(256) { index -> (index * 31 + 7).toByte() }
            temp.file.writeBytes(garbage)

            val result = temp.gate(writer = dispatcher).exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.Corrupt), result)
            assertFalse(temp.db.isOpen)
            assertArrayEquals(garbage, temp.file.readBytes())
        }
    }

    @Test
    public fun `damaged header fails with Corrupt and keeps file byte-identical`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.db.close()
            val bytes = temp.file.readBytes()
            bytes[0] = 'X'.code.toByte()
            temp.file.writeBytes(bytes)

            val reopened = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
            val result = WriteGate(reopened, dispatcher) { null }.exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.Corrupt), result)
            assertArrayEquals(bytes, temp.file.readBytes())
        }
    }

    @Test
    public fun `truncated database file fails with Corrupt and keeps bytes untouched`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.gate(writer = dispatcher).exclusive {
                checkpointAndVacuum()
                skipPublish()
            }
            temp.db.close()
            val fullBytes = temp.file.readBytes()
            val truncated = fullBytes.copyOf(4096)
            temp.file.writeBytes(truncated)

            val reopened = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
            val result = WriteGate(reopened, dispatcher) { null }.exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.Corrupt), result)
            assertArrayEquals(truncated, temp.file.readBytes())
        }
    }

    @Test
    public fun `orphan WAL with no main file fails with Corrupt and keeps WAL byte-identical`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val walBytes = "uncommitted-wal-bytes".toByteArray()
            temp.walFile.writeBytes(walBytes)

            val result = temp.gate(writer = dispatcher).exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.Corrupt), result)
            assertFalse(temp.file.exists())
            assertArrayEquals(walBytes, temp.walFile.readBytes())
        }
    }

    @Test
    public fun `newer user_version in WAL fails with NewerVersion and keeps db and WAL byte-identical`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            temp.gate(writer = dispatcher).exclusive {
                checkpointAndVacuum()
                skipPublish()
            }
            temp.db.close()

            // Write user_version = 7 while keeping WAL uncheckpointed by leaving a second reader open during commit,
            // then closing with WAL preserved via SQLITE_FCNTL / copying before close.
            val snapshotDir = File(temp.directory, "wal-copy").apply { mkdirs() }
            val copiedDb = File(snapshotDir, "habits.db")
            val copiedWal = File("${copiedDb.path}-wal")
            val driver = BundledSQLiteDriver()
            val writerConn = driver.open(temp.file.path, SQLITE_OPEN_READWRITE)
            val blockerConn = driver.open(temp.file.path, SQLITE_OPEN_READWRITE)
            try {
                writerConn.prepare("PRAGMA journal_mode = WAL").use { it.step() }
                blockerConn.prepare("BEGIN").use { it.step() }
                blockerConn.prepare("SELECT count(*) FROM meta").use { it.step() }
                writerConn.prepare("PRAGMA user_version = 7").use { it.step() }
                // Copy main DB + WAL while blocker prevents close-time checkpoint.
                temp.file.copyTo(copiedDb, overwrite = true)
                temp.walFile.copyTo(copiedWal, overwrite = true)
            } finally {
                blockerConn.prepare("COMMIT").use { it.step() }
                blockerConn.close()
                writerConn.close()
            }

            val expectedDbBytes = copiedDb.readBytes()
            val expectedWalBytes = copiedWal.readBytes()
            assertTrue(expectedWalBytes.isNotEmpty(), "WAL file must carry the uncheckpointed user_version update")

            val reopened = HabitsDb(file = copiedDb, io = dispatcher, freeBytes = { Long.MAX_VALUE })
            val result = WriteGate(reopened, dispatcher) { null }.exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.NewerVersion(found = 7)), result)
            assertArrayEquals(expectedDbBytes, copiedDb.readBytes())
            assertArrayEquals(expectedWalBytes, copiedWal.readBytes())
        }
    }

    @Test
    public fun `user_version 0 with tables fails with Corrupt and keeps bytes identical`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            val conn = BundledSQLiteDriver().open(temp.file.path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE)
            try {
                conn.prepare("CREATE TABLE stray (id TEXT)").use { it.step() }
            } finally {
                conn.close()
            }
            val before = temp.file.readBytes()

            val result = temp.gate(writer = dispatcher).exclusive { open() }

            assertEquals(OpenResult.CannotOpen(OpenProblem.Corrupt), result)
            assertArrayEquals(before, temp.file.readBytes())
        }
    }

    @Test
    public fun `reader connection refuses INSERT and refuses WAL checkpoint`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            // Write a row via writer so WAL has data.
            temp.gate(writer = dispatcher).turn {
                meta.set(MetaKey.THEME, "dark")
            }

            temp.db.withReaderConnectionForTest { readerConn ->
                assertFailsWith<SQLiteException> {
                    readerConn.prepare("INSERT INTO meta (key, value) VALUES ('x', 'y')").use { it.step() }
                }

                // A read-only connection must never checkpoint the WAL (either throws SQLiteException
                // or reports busy=1, log=-1, checkpointed=-1).
                val checkpointed = try {
                    readerConn.prepare("PRAGMA wal_checkpoint(TRUNCATE)").use { stmt ->
                        if (stmt.step()) stmt.getInt(2) else -1
                    }
                } catch (_: SQLiteException) {
                    -1
                }
                assertTrue(checkpointed <= 0, "Reader connection must not checkpoint WAL, got $checkpointed")
            }
        }
    }
}
