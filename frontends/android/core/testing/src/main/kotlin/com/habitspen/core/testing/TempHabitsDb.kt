package com.habitspen.core.testing

import com.habitspen.core.database.ChangeSet
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.OpenResult
import com.habitspen.core.database.SnapshotReads
import com.habitspen.core.database.WriteGate
import kotlinx.coroutines.CoroutineDispatcher
import java.io.File
import java.nio.file.Files

/**
 * Temporary on-disk `habits.db` fixture for JVM tests that need WAL, a second connection,
 * and reopening on the bundled SQLite engine (02b §3.8, 04 §10).
 */
public class TempHabitsDb private constructor(
    /** Temporary directory holding `habits.db`, `-wal`, and `-shm`. */
    public val directory: File,
    /** Main SQLite database file path. */
    public val file: File,
    /** Open or ready-to-open [HabitsDb] instance pointing at [file]. */
    public val db: HabitsDb,
    private val io: CoroutineDispatcher,
) : AutoCloseable {

    /** Sidecar WAL file for [file]. */
    public val walFile: File = File("${file.path}-wal")

    /** Sidecar SHM index file for [file]. */
    public val shmFile: File = File("${file.path}-shm")

    /**
     * Builds a [WriteGate] attached to [db] on [writer] with the given [prepare] callback.
     */
    public fun gate(
        writer: CoroutineDispatcher = io,
        prepare: SnapshotReads.(ChangeSet) -> (() -> Unit)? = { null },
    ): WriteGate = WriteGate(db = db, writer = writer, prepare = prepare)

    /**
     * Closes the current [db] and returns a brand-new unopened [HabitsDb] pointed at the same [file].
     */
    public fun reopen(ioDispatcher: CoroutineDispatcher = io, freeBytes: () -> Long = { Long.MAX_VALUE }): HabitsDb {
        db.close()
        return HabitsDb(file = file, io = ioDispatcher, freeBytes = freeBytes)
    }

    /** Closes [db] and deletes the temporary directory and all SQLite sidecar files. */
    override fun close() {
        db.close()
        directory.deleteRecursively()
    }

    /** Factory helpers for [TempHabitsDb]. */
    public companion object {
        /** Creates an empty temporary directory with an unopened [HabitsDb]. */
        public fun create(io: CoroutineDispatcher, freeBytes: () -> Long = { Long.MAX_VALUE }): TempHabitsDb {
            val dir = Files.createTempDirectory("habitspen-db-test-").toFile()
            val file = File(dir, "habits.db")
            val db = HabitsDb(file = file, io = io, freeBytes = freeBytes)
            return TempHabitsDb(directory = dir, file = file, db = db, io = io)
        }

        /** Creates and opens a fresh temporary [HabitsDb], asserting [OpenResult.Ready]. */
        public suspend fun open(io: CoroutineDispatcher, freeBytes: () -> Long = { Long.MAX_VALUE }): TempHabitsDb {
            val temp = create(io = io, freeBytes = freeBytes)
            val result = temp.gate(writer = io).exclusive {
                val opened = open()
                skipPublish()
                opened
            }
            check(result is OpenResult.Ready) { "Expected TempHabitsDb to open cleanly, got $result" }
            return temp
        }
    }
}
