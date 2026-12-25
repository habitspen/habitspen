package com.habitspen.core.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_CREATE
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.foldCase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.time.LocalDate

private const val SQLITE_HEADER_LENGTH = 16
private val SQLITE_HEADER_BYTES: ByteArray = "SQLite format 3\u0000".toByteArray(StandardCharsets.US_ASCII)

/**
 * Owns the `habits.db` file and its two bundled SQLite connections: one writer and one reader
 * (04 §2, §5, ADR 0007, ADR 0015).
 *
 * Construction stores only parameters and touches no disk (stage-a.md §2.2). Opening and writing
 * happen through [WriteGate]; on-demand reads run on [io] behind the reader's [Mutex].
 */
public class HabitsDb(private val file: File, internal val io: CoroutineDispatcher, private val freeBytes: () -> Long) {
    private val driver = BundledSQLiteDriver()
    private val readerMutex = Mutex()
    private var writerCache: StatementCache? = null
    private var readerCache: StatementCache? = null
    private var rawReaderConnection: SQLiteConnection? = null
    private var writerTxActive: Boolean = false

    /** True once both the writer and reader connections are open. */
    public val isOpen: Boolean
        get() = writerCache != null && readerCache != null

    /**
     * Classifies a failure after any open or write error using disk and integrity checks,
     * never by parsing SQLite error text (04 §2).
     */
    public fun classifyFailure(): OpenProblem = classifyDbFailure(driver, file, freeBytes)

    /** Reads one live entry (including its note) on the reader connection. */
    public suspend fun entry(habitId: HabitId, day: LocalDate): Entry? = readOnReader { entry(habitId, day) }

    /** Reads the note of one live entry on the reader connection, or null if absent/deleted. */
    public suspend fun entryNote(habitId: HabitId, day: LocalDate): String? = readOnReader { entry(habitId, day)?.note }

    /** Reads one live day note on the reader connection, or null if absent/deleted. */
    public suspend fun dayNote(day: LocalDate): DayNote? = readOnReader { dayNote(day) }

    /** Reads habit IDs that have a non-empty entry note on [day], using the reader connection. */
    public suspend fun habitsWithNoteOn(day: LocalDate): Set<HabitId> = readOnReader { habitsWithNoteOn(day) }

    /**
     * Executes [block] on the read-only connection inside a single `BEGIN ... COMMIT` snapshot
     * transaction on [io], serialized by the reader's [Mutex] (04 §2).
     */
    public suspend fun <T> readOnReader(block: SnapshotReads.() -> T): T = readerMutex.withLock {
        withContext(io) {
            val cache = checkNotNull(readerCache) { "HabitsDb reader is not open" }
            var finished = false
            try {
                cache.exec(ConnectionSql.BEGIN_READ) { it.prepare(ConnectionSql.BEGIN_READ) }
                val value = SnapshotReads(cache).block()
                cache.exec(ConnectionSql.COMMIT) { it.prepare(ConnectionSql.COMMIT) }
                finished = true
                value
            } finally {
                if (!finished) {
                    rollbackReaderQuietly(cache)
                }
            }
        }
    }

    /**
     * Closes the reader connection first and then the writer connection, avoiding SQLite 3.50.1's
     * concurrent WAL-reset bug (04 §2).
     */
    public fun close() {
        val reader = readerCache
        val writer = writerCache
        readerCache = null
        rawReaderConnection = null
        writerCache = null
        writerTxActive = false
        val readerError = closeCapturingError(reader)
        val writerError = closeCapturingError(writer)
        val firstError = readerError ?: writerError
        if (firstError != null) {
            throw firstError
        }
    }

    internal fun openOnWriter(): OpenResult {
        if (isOpen) return OpenResult.Ready
        return when (val decision = inspectFileBeforeWrite(driver, file, freeBytes)) {
            is OpenDecision.Refuse -> OpenResult.CannotOpen(decision.problem)
            is OpenDecision.CreateFresh -> openWriterAndReader(createFresh = true)
            is OpenDecision.OpenExisting -> openWriterAndReader(createFresh = false)
            is OpenDecision.Migrate -> openWriterAndReader(createFresh = false)
        }
    }

    internal val activeWriterCache: StatementCache
        get() = checkNotNull(writerCache) { "HabitsDb writer is not open" }

    internal val writerReads: SnapshotReads
        get() = SnapshotReads(activeWriterCache)

    internal fun beginOnWriter(immediate: Boolean) {
        val cache = activeWriterCache
        if (immediate) {
            cache.exec(ConnectionSql.BEGIN_IMMEDIATE) { it.prepare(ConnectionSql.BEGIN_IMMEDIATE) }
        } else {
            cache.exec(ConnectionSql.BEGIN_READ) { it.prepare(ConnectionSql.BEGIN_READ) }
        }
        writerTxActive = true
    }

    internal fun commitOnWriter() {
        activeWriterCache.exec(ConnectionSql.COMMIT) { it.prepare(ConnectionSql.COMMIT) }
        writerTxActive = false
    }

    internal fun rollbackIfActiveOnWriter() {
        if (!writerTxActive) return
        val cache = writerCache ?: return
        writerTxActive = false
        try {
            cache.exec(ConnectionSql.ROLLBACK) { it.prepare(ConnectionSql.ROLLBACK) }
        } catch (_: SQLiteException) {
            // Rollback failed after an earlier error; leave the earlier exception to propagate.
        }
    }

    internal suspend fun checkpointAndVacuumOnWriter(writerDispatcher: CoroutineDispatcher): OpenProblem? =
        readerMutex.withLock {
            withContext(writerDispatcher) {
                val cache = activeWriterCache
                try {
                    cache.truncateWal() ?: run {
                        cache.execOneShot { it.prepare(ConnectionSql.VACUUM) }
                        cache.truncateWal()
                    }
                } catch (_: SQLiteException) {
                    classifyFailure()
                }
            }
        }

    internal suspend fun checkpointTruncateOnWriter(writerDispatcher: CoroutineDispatcher): OpenProblem? =
        readerMutex.withLock {
            withContext(writerDispatcher) {
                val cache = activeWriterCache
                try {
                    cache.truncateWal()
                } catch (_: SQLiteException) {
                    classifyFailure()
                }
            }
        }

    internal suspend fun shrinkMemoryOnBoth(writerDispatcher: CoroutineDispatcher) {
        withContext(writerDispatcher) {
            writerCache?.execOneShot { it.prepare(ConnectionSql.PRAGMA_SHRINK_MEMORY) }
        }
        readerMutex.withLock {
            withContext(io) {
                readerCache?.execOneShot { it.prepare(ConnectionSql.PRAGMA_SHRINK_MEMORY) }
            }
        }
    }

    internal suspend fun <T> withReaderConnectionForTest(block: (SQLiteConnection) -> T): T = readerMutex.withLock {
        withContext(io) {
            val connection = checkNotNull(rawReaderConnection) { "HabitsDb reader is not open" }
            block(connection)
        }
    }

    private fun openWriterAndReader(createFresh: Boolean): OpenResult {
        val existingLength = if (file.exists()) file.length() else 0L
        if (createFresh && freeBytes() < maxOf(a = Schema.MIN_FREE_BYTES, b = existingLength)) {
            return OpenResult.CannotOpen(OpenProblem.StorageFull)
        }
        file.parentFile?.mkdirs()
        val flags = if (createFresh) SQLITE_OPEN_READWRITE or SQLITE_OPEN_CREATE else SQLITE_OPEN_READWRITE
        return try {
            val wCache = StatementCache(driver.open(file.path, flags))
            writerCache = wCache
            if (!configureWriterConnection(wCache)) {
                closeQuietly()
                return OpenResult.CannotOpen(OpenProblem.Io)
            }
            if (createFresh) {
                initializeFreshSchema(wCache)
            }
            val readerConn = driver.open(file.path, SQLITE_OPEN_READONLY)
            rawReaderConnection = readerConn
            val rCache = StatementCache(readerConn)
            configureReaderConnection(rCache)
            readerCache = rCache
            OpenResult.Ready
        } catch (_: SQLiteException) {
            rollbackIfActiveOnWriter()
            closeQuietly()
            OpenResult.CannotOpen(classifyFailure())
        }
    }

    private fun initializeFreshSchema(cache: StatementCache) {
        var committed = false
        try {
            beginOnWriter(immediate = true)
            Schema.createFresh(cache)
            commitOnWriter()
            committed = true
        } finally {
            if (!committed) {
                rollbackIfActiveOnWriter()
            }
        }
    }

    private fun closeQuietly() {
        try {
            close()
        } catch (_: SQLiteException) {
            // Best-effort cleanup after an open failure.
        }
    }
}

// SQLite signals a busy checkpoint through column zero, even if stepping the statement succeeded.

/** [HabitsDb.readOnReader], with a failure of SQLite, or a file that isn't open, as an answer. */
public suspend fun <T> HabitsDb.tryReadOnReader(block: SnapshotReads.() -> T): GateResult<T> = try {
    if (isOpen) GateResult.Ok(readOnReader(block)) else GateResult.Failed(OpenProblem.Corrupt)
} catch (_: SQLiteException) {
    GateResult.Failed(withContext(io) { classifyFailure() })
}

private fun StatementCache.truncateWal(): OpenProblem? {
    val busy = singleIntOrNull(
        key = ConnectionSql.PRAGMA_WAL_CHECKPOINT_TRUNCATE,
        prepare = { it.prepare(ConnectionSql.PRAGMA_WAL_CHECKPOINT_TRUNCATE) },
    )
    return if (busy == 0) null else OpenProblem.Io
}

private fun inspectFileBeforeWrite(driver: BundledSQLiteDriver, file: File, freeBytes: () -> Long): OpenDecision {
    val walFile = File("${file.path}-wal")
    val exists = file.exists()
    val length = if (exists) file.length() else 0L
    val walHasContent = walFile.exists() && walFile.length() > 0L

    if (!exists || length == 0L) {
        return decideOpen(FileInspection(fileExists = exists, fileLength = length, walHasContent = walHasContent))
    }
    if (!hasValidSqliteHeader(file)) {
        return OpenDecision.Refuse(OpenProblem.Corrupt)
    }
    var cache: StatementCache? = null
    return try {
        val opened = StatementCache(driver.open(file.path, SQLITE_OPEN_READONLY))
        cache = opened
        val version = opened.singleIntOrNull(
            key = ConnectionSql.PRAGMA_USER_VERSION,
            prepare = { it.prepare(ConnectionSql.PRAGMA_USER_VERSION) },
        ) ?: 0
        val hasTables = opened.singleTextOrNull(
            key = ConnectionSql.SELECT_FIRST_USER_TABLE,
            prepare = { it.prepare(ConnectionSql.SELECT_FIRST_USER_TABLE) },
        ) != null
        val decision = decideOpen(
            FileInspection(
                fileExists = true,
                fileLength = length,
                walHasContent = walHasContent,
                userVersion = version,
                hasTables = hasTables,
            ),
        )
        if (decision is OpenDecision.Refuse) {
            decision
        } else {
            val quickCheck = opened.singleTextOrNull(
                key = ConnectionSql.PRAGMA_QUICK_CHECK,
                prepare = { it.prepare(ConnectionSql.PRAGMA_QUICK_CHECK) },
            )
            if (quickCheck?.foldCase() == "ok") decision else OpenDecision.Refuse(OpenProblem.Corrupt)
        }
    } catch (_: SQLiteException) {
        OpenDecision.Refuse(classifyDbFailure(driver, file, freeBytes))
    } finally {
        closeCapturingError(cache)
    }
}

private fun classifyDbFailure(driver: BundledSQLiteDriver, file: File, freeBytes: () -> Long): OpenProblem {
    val exists = file.exists()
    val length = if (exists) file.length() else 0L
    if (exists && length > 0L && !hasValidSqliteHeader(file)) {
        return OpenProblem.Corrupt
    }
    if (freeBytes() < maxOf(a = Schema.MIN_FREE_BYTES, b = length)) {
        return OpenProblem.StorageFull
    }
    if (exists && length > 0L && !passesQuickCheckOnFile(driver, file)) {
        return OpenProblem.Corrupt
    }
    return OpenProblem.Io
}

private fun passesQuickCheckOnFile(driver: BundledSQLiteDriver, file: File): Boolean {
    var cache: StatementCache? = null
    return try {
        val opened = StatementCache(driver.open(file.path, SQLITE_OPEN_READONLY))
        cache = opened
        val answer = opened.singleTextOrNull(
            key = ConnectionSql.PRAGMA_QUICK_CHECK,
            prepare = { it.prepare(ConnectionSql.PRAGMA_QUICK_CHECK) },
        )
        answer?.foldCase() == "ok"
    } catch (_: SQLiteException) {
        false
    } finally {
        closeCapturingError(cache)
    }
}

private fun configureWriterConnection(cache: StatementCache): Boolean {
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_BUSY_TIMEOUT) }
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_FOREIGN_KEYS_OFF) }
    val mode = cache.singleTextOrNull(
        key = ConnectionSql.PRAGMA_JOURNAL_MODE_WAL,
        prepare = { it.prepare(ConnectionSql.PRAGMA_JOURNAL_MODE_WAL) },
    )
    if (mode?.foldCase() != "wal") {
        return false
    }
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_SYNCHRONOUS_NORMAL) }
    return true
}

private fun configureReaderConnection(cache: StatementCache) {
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_BUSY_TIMEOUT) }
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_FOREIGN_KEYS_OFF) }
    cache.execOneShot { it.prepare(ConnectionSql.PRAGMA_SYNCHRONOUS_NORMAL) }
}

private fun rollbackReaderQuietly(cache: StatementCache) {
    try {
        cache.exec(ConnectionSql.ROLLBACK) { it.prepare(ConnectionSql.ROLLBACK) }
    } catch (_: SQLiteException) {
        // Rollback after reader failure; original exception propagates.
    }
}

private fun closeCapturingError(cache: StatementCache?): SQLiteException? {
    if (cache == null) return null
    return try {
        cache.close()
        null
    } catch (error: SQLiteException) {
        error
    }
}

private fun hasValidSqliteHeader(file: File): Boolean {
    if (file.length() < SQLITE_HEADER_LENGTH) return false
    val buffer = ByteArray(SQLITE_HEADER_LENGTH)
    return try {
        FileInputStream(file).use { stream ->
            var offset = 0
            while (offset < SQLITE_HEADER_LENGTH) {
                val read = stream.read(buffer, offset, SQLITE_HEADER_LENGTH - offset)
                if (read < 0) return false
                offset += read
            }
        }
        buffer.contentEquals(SQLITE_HEADER_BYTES)
    } catch (_: IOException) {
        false
    }
}
