package com.habitspen.feature.settings.data

import com.habitspen.core.data.FileResult
import com.habitspen.core.data.FileSource
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StageResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

private const val CHUNK = 64 * 1024

/** How writing a file ended. [UNCHECKED]: written, but the storage app won't let it be read back. */
internal enum class SaveOutcome { SAVED, UNCHECKED, FAILED }

/** Writes the phone's data into a picked file and reads a picked file into the store (04b §2). */
internal class FileWork(
    private val store: HabitStore,
    private val documents: Documents,
    private val io: CoroutineDispatcher,
) {
    /**
     * Writes what [pick] names into [uri] and reads it back: *saved* is said only of a file that
     * holds what was written. A file that didn't come out is deleted again.
     */
    suspend fun save(uri: String, pick: Pick): SaveOutcome {
        var isKept = false
        return try {
            val written = write(uri, pick)
            val outcome = if (written is FileResult.Written) check(uri, written) else SaveOutcome.FAILED
            isKept = outcome != SaveOutcome.FAILED
            outcome
        } finally {
            // The half file goes even when the save itself was cancelled.
            if (!isKept) withContext(NonCancellable) { drop(uri) }
        }
    }

    private suspend fun drop(uri: String): Unit = withContext(io) { documents.delete(uri) }

    /** Reads [uri] into the stage, as a backup to restore or as a file to import. */
    suspend fun stage(uri: String, pick: Pick): StageResult {
        val size = withContext(io) { documents.size(uri) }
        val source = FileSource(sizeBytes = size) { documents.input(uri) }
        return if (pick == Pick.OPEN_BACKUP) store.backups.stageBackup(source) else store.backups.stageImport(source)
    }

    private suspend fun write(uri: String, pick: Pick): FileResult = withContext(io) {
        try {
            // Closed here: some storage apps take the file only then, and may still refuse.
            documents.output(uri).use { out -> writeInto(out, pick) }
        } catch (_: IOException) {
            FileResult.Failed(storageFull = false)
        }
    }

    private suspend fun writeInto(out: OutputStream, pick: Pick): FileResult = when (pick) {
        Pick.SAVE_BACKUP -> store.backups.save(out)
        Pick.SAVE_HABITS -> store.backups.exportHabits(out)
        Pick.SAVE_JOURNAL -> store.backups.exportJournal(out)
        Pick.OPEN_BACKUP, Pick.OPEN_IMPORT -> error("$pick writes no file")
    }

    private suspend fun check(uri: String, written: FileResult.Written): SaveOutcome = withContext(io) {
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var length = 0L
            documents.input(uri).use { input ->
                val chunk = ByteArray(CHUNK)
                var read = input.read(chunk)
                while (read >= 0) {
                    ensureActive()
                    digest.update(chunk, 0, read)
                    length += read
                    read = input.read(chunk)
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
            if (length == written.bytes && sha256 == written.sha256) SaveOutcome.SAVED else SaveOutcome.FAILED
        } catch (_: IOException) {
            SaveOutcome.UNCHECKED
        }
    }
}
