package com.habitspen.core.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.TempHabitsDb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Verifies WAL crash recovery (with and without `-shm`), full-disk creation failure leaving
 * nothing half-made, and hard process kills (`destroyForcibly()`) between commits and mid-commit
 * (04 §10, stage-a.md §3 A5). Parity: SY-01.
 */
public class CrashRecoveryTest {

    private val day: LocalDate = LocalDate.of(2026, 12, 22)

    @Test
    public fun `uncheckpointed WAL files recover all committed rows with and without shm`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.open(io = dispatcher).use { temp ->
            // Hold a reader open via TempHabitsDb while committing via WriteGate, then copy the
            // files before closing so the latest commit lives strictly in the -wal file.
            val gate = temp.gate(writer = dispatcher)
            gate.turn {
                habits.put(
                    Habit(
                        id = HabitId("h-wal"),
                        name = "WAL Habit",
                        kind = HabitKind.CHECK,
                        startDate = day,
                        schedule = listOf(ScheduleSegment(day, WeekdayMask.EVERY_DAY)),
                        updatedAt = 500L,
                    ),
                    dirty = true,
                )
                entries.put(
                    Entry(habitId = HabitId("h-wal"), day = day, value = 100, note = "in-wal", updatedAt = 501L),
                    dirty = true,
                )
                meta.set(MetaKey.CURSOR, "cur-42")
                meta.set(MetaKey.THEME, "black")
            }

            assertTrue(temp.walFile.exists() && temp.walFile.length() > 0L, "Expected non-empty WAL after write")

            for (includeShm in listOf(true, false)) {
                val copyDir = File(temp.directory, "copy-shm-$includeShm").apply { mkdirs() }
                val copiedDb = File(copyDir, "habits.db")
                temp.file.copyTo(copiedDb, overwrite = true)
                temp.walFile.copyTo(File("${copiedDb.path}-wal"), overwrite = true)
                if (includeShm && temp.shmFile.exists()) {
                    temp.shmFile.copyTo(File("${copiedDb.path}-shm"), overwrite = true)
                }

                val recovered = HabitsDb(file = copiedDb, io = dispatcher, freeBytes = { Long.MAX_VALUE })
                try {
                    val recGate = WriteGate(recovered, dispatcher) { null }
                    assertEquals(OpenResult.Ready, recGate.exclusive { open() })
                    val (loadedHabits, loadedEntry, cursor, theme) = recGate.exclusive {
                        val result = read {
                            RecoveredSnapshot(
                                habits = habits().items,
                                entry = entry(HabitId("h-wal"), day),
                                cursor = meta(MetaKey.CURSOR),
                                theme = meta(MetaKey.THEME),
                            )
                        }
                        skipPublish()
                        result
                    }
                    assertEquals(listOf(HabitId("h-wal")), loadedHabits.map { it.id })
                    assertEquals(100, loadedEntry?.value)
                    assertEquals("in-wal", loadedEntry?.note)
                    assertEquals("cur-42", cursor)
                    assertEquals("black", theme)
                } finally {
                    recovered.close()
                }
            }
        }
    }

    @Test
    public fun `full disk while creating leaves nothing half-made and reports StorageFull`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher, freeBytes = { 0L }).use { temp ->
            val result = temp.gate(writer = dispatcher).exclusive { open() }
            assertEquals(OpenResult.CannotOpen(OpenProblem.StorageFull), result)
            assertFalse(temp.db.isOpen)
            assertFalse(temp.file.exists(), "Failed creation on full disk must not leave a half-made file")
        }
    }

    @Test
    public fun `max_page_count failure mid-schema rolls back cleanly so next open succeeds`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            // Simulate a mid-creation SQLITE_FULL via PRAGMA max_page_count = 2 on a brand-new empty DB.
            val conn = BundledSQLiteDriver().open(temp.file.path, SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE)
            try {
                conn.prepare("PRAGMA max_page_count = 2").use { it.step() }
                conn.prepare("BEGIN IMMEDIATE").use { it.step() }
                val cache = StatementCache(conn)
                var threw = false
                try {
                    Schema.createFresh(cache)
                } catch (_: androidx.sqlite.SQLiteException) {
                    threw = true
                    conn.prepare("ROLLBACK").use { it.step() }
                }
                assertTrue(threw, "Schema creation must hit max_page_count limit")
            } finally {
                conn.close()
            }

            // Rolled-back file has user_version = 0 and no tables, so HabitsDb recovers cleanly.
            val result = temp.gate(writer = dispatcher).exclusive { open() }
            assertEquals(OpenResult.Ready, result)
            assertTrue(temp.db.isOpen)
        }
    }

    @Test
    public fun `second JVM process killed with destroyForcibly between commits preserves every committed row`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            TempHabitsDb.create(io = dispatcher).use { temp ->
                runAndKillChildProcess(temp.file.path, mode = "between_commits")

                val reopened = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
                try {
                    val gate = WriteGate(reopened, dispatcher) { null }
                    assertEquals(OpenResult.Ready, gate.exclusive { open() })
                    val (habitIds, cursor) = gate.exclusive {
                        val data = read { habits().items.map { it.id.value } to meta(MetaKey.CURSOR) }
                        skipPublish()
                        data
                    }
                    assertEquals(
                        listOf("committed-1", "committed-2", "committed-3", "committed-4", "committed-5"),
                        habitIds,
                    )
                    assertEquals("batch-1", cursor)
                } finally {
                    reopened.close()
                }
            }
        }

    @Test
    public fun `child JVM killed mid-commit keeps committed batch and drops partial one`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        TempHabitsDb.create(io = dispatcher).use { temp ->
            runAndKillChildProcess(temp.file.path, mode = "mid_commit")

            val reopened = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
            try {
                val gate = WriteGate(reopened, dispatcher) { null }
                assertEquals(OpenResult.Ready, gate.exclusive { open() })
                val (habitIds, cursor) = gate.exclusive {
                    val data = read { habits().items.map { it.id.value } to meta(MetaKey.CURSOR) }
                    skipPublish()
                    data
                }
                assertEquals(
                    listOf("committed-1", "committed-2", "committed-3", "committed-4", "committed-5"),
                    habitIds,
                )
                assertEquals("batch-1", cursor)
            } finally {
                reopened.close()
            }
        }
    }

    private suspend fun runAndKillChildProcess(dbPath: String, mode: String) {
        val javaBin = File(System.getProperty("java.home"), "bin/java").path
        val classpath = System.getProperty("java.class.path")
        val process = ProcessBuilder(
            javaBin,
            "-cp",
            classpath,
            "com.habitspen.core.database.CrashWriterMain",
            dbPath,
            mode,
        ).redirectErrorStream(true).start()

        try {
            val readyLine = process.inputStream.bufferedReader().readLine()
            assertEquals("READY", readyLine, "Child writer process did not reach READY state")
        } finally {
            process.destroyForcibly()
            val exited = process.waitFor(10L, TimeUnit.SECONDS)
            assertTrue(exited, "Child writer process did not terminate after destroyForcibly()")
        }
        assertNotNull(File(dbPath))
        waitUntilWindowsReleases(File("$dbPath-shm"))
    }

    /**
     * Windows can keep a killed process's memory mapping of `-shm` for a moment, and SQLite's reset of
     * that file on the next open then fails (SQLITE_IOERR_TRUNCATE, 1546). Waits until the same reset
     * works. Linux and Android have no such rule, so nothing happens there.
     */
    private suspend fun waitUntilWindowsReleases(shmFile: File, realTime: CoroutineDispatcher = Dispatchers.IO): Unit =
        withContext(realTime) {
            if (!System.getProperty("os.name").startsWith("Windows")) return@withContext
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10L)
            while (true) {
                try {
                    FileChannel.open(shmFile.toPath(), StandardOpenOption.WRITE).use { it.truncate(0L) }
                    return@withContext
                } catch (failure: IOException) {
                    if (System.nanoTime() > deadline) throw failure
                    delay(20L)
                }
            }
        }

    private data class RecoveredSnapshot(
        val habits: List<Habit>,
        val entry: Entry?,
        val cursor: String?,
        val theme: String?,
    )
}
