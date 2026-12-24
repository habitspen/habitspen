package com.habitspen.core.data

import com.habitspen.core.database.ExclusiveTurn
import com.habitspen.core.database.HabitsDb
import com.habitspen.core.database.MetaKey
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.withStage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.time.Clock
import java.time.ZoneOffset

private const val SPARE_BYTES = 20L * 1024L * 1024L

/** Where files that are being read wait, and how much room there is (ADR 0011). */
public class BackupFiles(
    /** `cacheDir/import/`: the stage and a cached pick. */
    public val folder: File,
    /** The free space where [folder] lies. */
    public val freeBytes: () -> Long,
    /** Where files are read, checked and staged. */
    public val io: CoroutineDispatcher,
)

/** A picked file. */
public class FileSource(
    /** Its size where the picker says it, else null. */
    public val sizeBytes: Long?,
    /** Opens it from the start. */
    public val open: () -> InputStream,
)

internal class BackupHooks(val beforeRestoreCommit: () -> Unit = {}, val beforeImportCommit: () -> Unit = {})

/**
 * Turns the phone's data into a file and a file into data (04b, `stage-c.md §3.3`). One file at a
 * time; a restore and an import are all or nothing.
 */
public class Backups internal constructor(
    private val db: HabitsDb,
    private val gate: WriteGate,
    private val clock: Clock,
    private val files: BackupFiles,
    private val idGenerator: () -> String,
    private val hooks: BackupHooks,
) {
    // Reading a file never suspends, so one thread at a time is one file at a time.
    private val oneAtATime = files.io.limitedParallelism(1)
    private val staging = Staging(clock = clock, files = files, idGenerator = idGenerator)

    /** Writes a backup of everything into [out], which the caller closes. */
    public suspend fun save(out: OutputStream): FileResult = written(out) { writer, stopIfCancelled ->
        db.readOnReader { writeBackup(writer, staging.moment(), exportedAt(clock), stopIfCancelled) }
    }

    /** Writes the habits log as CSV into [out], which the caller closes. */
    public suspend fun exportHabits(out: OutputStream): FileResult = written(out) { writer, stopIfCancelled ->
        db.readOnReader { writeHabitsCsv(writer, stopIfCancelled) }
        null
    }

    /** Writes the journal as CSV into [out], which the caller closes. */
    public suspend fun exportJournal(out: OutputStream): FileResult = written(out) { writer, stopIfCancelled ->
        db.readOnReader { writeJournalCsv(writer, stopIfCancelled) }
        null
    }

    /** Reads and checks a backup into the stage; nothing on the phone changes yet. */
    public suspend fun stageBackup(source: FileSource): StageResult = withContext(oneAtATime) {
        val context = currentCoroutineContext()
        staging.backup(source) { context.ensureActive() }
    }

    /** Reads and checks a file to import into the stage; nothing on the phone changes yet. */
    public suspend fun stageImport(source: FileSource): StageResult = withContext(oneAtATime) {
        val context = currentCoroutineContext()
        staging.import(source) { context.ensureActive() }
    }

    /** Replaces everything on this phone with what [picked] holds, in one transaction. */
    public suspend fun restore(picked: Staged): WriteResult<Unit> {
        val waiting = withContext(oneAtATime) { staging.claim(picked, isImport = false) } ?: return WriteResult.Gone
        return try {
            gate.tryExclusive { replaceEverything(staging.stageFile(picked.id)) }.toWriteResult()
        } finally {
            withContext(NonCancellable) { letGo(waiting, isKept = false) }
        }
    }

    /**
     * Takes [picked] in under [mode], in one transaction. The stage stays when nothing was saved,
     * so that the other way can be tried.
     */
    public suspend fun apply(picked: Staged, mode: ImportMode): WriteResult<Unit> {
        val waiting = withContext(oneAtATime) { staging.claim(picked, isImport = true) } ?: return WriteResult.Gone
        var isSaved = false
        return try {
            val result = gate.tryExclusive { takeIn(waiting, mode) }.toWriteResult()
            isSaved = result is WriteResult.Saved
            result
        } finally {
            withContext(NonCancellable) { letGo(waiting, isKept = !isSaved) }
        }
    }

    private suspend fun letGo(waiting: Picked, isKept: Boolean) {
        withContext(oneAtATime) {
            if (isKept) staging.putBack(waiting) else staging.stageFile(waiting.staged.id).delete()
        }
    }

    /** Throws the stage away: the person closed the sheet. */
    public suspend fun discard(picked: Staged) {
        withContext(oneAtATime) { staging.drop(picked) }
    }

    /** Deletes what was left behind; at every process start, and in a wipe. */
    public fun cleanUp() {
        staging.forget()
        files.folder.deleteRecursively()
    }

    private suspend fun written(out: OutputStream, fill: suspend (Appendable, () -> Unit) -> String?): FileResult =
        withContext(files.io) {
            val context = currentCoroutineContext()
            val digest = MessageDigest.getInstance("SHA-256")
            val counted = CountingStream(DigestOutputStream(out, digest))
            try {
                val writer = BufferedWriter(OutputStreamWriter(counted, Charsets.UTF_8))
                val broken = fill(writer) { context.ensureActive() }
                writer.flush()
                if (broken == null) {
                    FileResult.Written(bytes = counted.count, sha256 = hex(digest.digest()))
                } else {
                    FileResult.BrokenRow(where = broken)
                }
            } catch (_: IOException) {
                FileResult.Failed(storageFull = files.freeBytes() < SPARE_BYTES)
            }
        }

    private suspend fun ExclusiveTurn.replaceEverything(file: File): WriteResult<Unit> {
        requireGuest()
        bumpEpoch()
        withStage(file) {
            tx {
                replaceWithStage(clock, idGenerator)
                hooks.beforeRestoreCommit()
            }
        }
        return WriteResult.Saved(Unit)
    }

    private suspend fun ExclusiveTurn.takeIn(waiting: Picked, mode: ImportMode): WriteResult<Unit> {
        requireGuest()
        bumpEpoch()
        return withStage(staging.stageFile(waiting.staged.id)) {
            tx {
                val refusal = importRefusal(waiting.counts, mode)
                if (refusal != null) {
                    WriteResult.Refused(refusal)
                } else {
                    if (mode == ImportMode.MERGE) {
                        addStage(clock, idGenerator)
                    } else {
                        replaceWithStage(clock, idGenerator)
                    }
                    hooks.beforeImportCommit()
                    WriteResult.Saved(Unit)
                }
            }
        }
    }
}

private suspend fun ExclusiveTurn.requireGuest() {
    check(read { meta(MetaKey.MODE) } == MODE_GUEST) { "Only a guest takes a file in; an account's import is Stage E" }
}

// UTC to the second, as `2026-12-24T09:30:00+00:00`.
private fun exportedAt(clock: Clock): String {
    val utc = clock.instant().atOffset(ZoneOffset.UTC).toLocalDateTime().withNano(0)
    val time = utc.toLocalTime()
    return "${utc.toLocalDate()}T${two(time.hour)}:${two(time.minute)}:${two(time.second)}+00:00"
}

private fun two(value: Int): String = value.toString().padStart(length = 2, padChar = '0')

private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
