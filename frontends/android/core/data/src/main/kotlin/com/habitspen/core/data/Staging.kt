package com.habitspen.core.data

import com.habitspen.core.database.StageCounts
import com.habitspen.core.database.StageDb
import com.habitspen.core.database.unlessSqliteFails
import com.habitspen.core.importer.BackupMoment
import com.habitspen.core.importer.BackupRead
import com.habitspen.core.importer.BackupReader
import com.habitspen.core.importer.BackupSink
import com.habitspen.core.importer.FileImporter
import com.habitspen.core.importer.ImportProblem
import com.habitspen.core.importer.ImportRead
import com.habitspen.core.importer.ImportSink
import com.habitspen.core.importer.ImportStamp
import com.habitspen.core.importer.startsLikeJson
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.ZoneOffset

private const val PICKED_NAME = "picked"
private const val BYTES_PER_MB = 1024L * 1024L
private const val SPARE_BYTES = 20L * BYTES_PER_MB
private const val ROWS_BETWEEN_LOOKS = 1_000
private const val MAX_IMPORT_FILE_BYTES = 50L * BYTES_PER_MB
private const val COPY_BUFFER = 8_192
private const val BACKUP_LABEL = "Habits Pen backup"

/** A read and checked file, waiting in the stage. */
internal class Picked(val staged: Staged, val counts: StageCounts, val isImport: Boolean)

internal class NoRoomLeft : RuntimeException()

/** Reads a picked file into the stage (ADR 0011); one file at a time, the caller sees to that. */
internal class Staging(
    private val clock: Clock,
    private val files: BackupFiles,
    private val idGenerator: () -> String,
) {
    private var lastId = 0L

    private var picked: Picked? = null

    // A file of its own for every pick: one being taken in is never written to by the next.
    fun stageFile(id: Long): File = File(files.folder, "stage-$id.db")

    private val pickedFile: File
        get() = File(files.folder, PICKED_NAME)

    /** A backup file, to restore. */
    fun backup(source: FileSource, stopIfCancelled: () -> Unit): StageResult =
        attempt(source, stopIfCancelled) { stage, id, look ->
            val reader = BackupReader(moment(), sinkOf(stage))
            when (source.open().use { reader.read(it, look) }) {
                BackupRead.Unreadable, BackupRead.NotText -> StageResult.Refused(FileProblem.NotABackup)
                BackupRead.SourceFailed -> StageResult.Refused(FileProblem.SourceFailed)
                BackupRead.Complete -> seal(stage, id, BACKUP_LABEL, skippedRows = 0, isImport = false)
            }
        }

    /** Any file that can be imported. */
    fun import(source: FileSource, stopIfCancelled: () -> Unit): StageResult =
        attempt(source, stopIfCancelled) { stage, id, look ->
            val importer = FileImporter(ImportSink(records = sinkOf(stage), put = stage::put), stamp())
            val read = if (source.open().use(::startsLikeJson)) {
                source.open().use { importer.readJson(it, look) }
            } else if (copy(source, stopIfCancelled)) {
                importer.readFile(pickedFile, look)
            } else {
                ImportRead.Refused(ImportProblem.Unreadable)
            }
            pickedFile.delete()
            when (read) {
                is ImportRead.Refused -> StageResult.Refused(read.problem.toFileProblem())

                is ImportRead.Complete ->
                    seal(stage, id, read.label, read.skippedRows, isImport = true, checksLinks = read.needsLinkCheck)
            }
        }

    /** Throws the stage and a copied pick away. */
    fun drop() {
        picked?.let { stageFile(it.staged.id).delete() }
        picked = null
        pickedFile.delete()
    }

    fun drop(staged: Staged) {
        if (picked?.staged == staged) drop()
    }

    /**
     * Hands [staged] to whoever takes it in: a second tap finds nothing, and the next pick doesn't
     * touch this one's file.
     */
    fun claim(staged: Staged, isImport: Boolean): Picked? {
        val waiting = picked
        if (waiting == null || waiting.isImport != isImport || waiting.staged != staged) return null
        picked = null
        return waiting
    }

    /** Takes [waiting] back after nothing was saved, unless another file was picked meanwhile. */
    fun putBack(waiting: Picked) {
        if (picked == null && lastId == waiting.staged.id) {
            picked = waiting
        } else {
            stageFile(waiting.staged.id).delete()
        }
    }

    fun forget() {
        picked = null
    }

    private fun attempt(
        source: FileSource,
        stopIfCancelled: () -> Unit,
        fill: (StageDb, Long, () -> Unit) -> StageResult,
    ): StageResult {
        drop()
        val needed = source.sizeBytes?.let { it * 2 + SPARE_BYTES }
        if (needed != null && files.freeBytes() < needed) {
            return StageResult.Refused(FileProblem.NoRoom(neededMb = megabytes(needed)))
        }
        val id = ++lastId
        var result: StageResult = StageResult.Refused(FileProblem.SourceFailed)
        try {
            result = filled(source, id, stopIfCancelled, fill)
        } finally {
            if (result !is StageResult.Ready) {
                stageFile(id).delete()
                pickedFile.delete()
            }
        }
        return result
    }

    private fun filled(
        source: FileSource,
        id: Long,
        stopIfCancelled: () -> Unit,
        fill: (StageDb, Long, () -> Unit) -> StageResult,
    ): StageResult {
        var rows = 0
        val look = {
            stopIfCancelled()
            rows++
            if (source.sizeBytes == null && rows % ROWS_BETWEEN_LOOKS == 0 && files.freeBytes() < SPARE_BYTES) {
                throw NoRoomLeft()
            }
        }
        val noRoom = StageResult.Refused(FileProblem.NoRoom(neededMb = megabytes(SPARE_BYTES)))
        val failed = {
            if (files.freeBytes() < SPARE_BYTES) noRoom else StageResult.Refused(FileProblem.SourceFailed)
        }
        return try {
            unlessSqliteFails { StageDb.create(stageFile(id)).use { stage -> fill(stage, id, look) } } ?: failed()
        } catch (_: NoRoomLeft) {
            noRoom
        } catch (_: IOException) {
            failed()
        }
    }

    // False when the file is longer than an import may be.
    private fun copy(source: FileSource, stopIfCancelled: () -> Unit): Boolean {
        files.folder.mkdirs()
        source.open().use { input ->
            pickedFile.outputStream().use { out ->
                val buffer = ByteArray(COPY_BUFFER)
                var total = 0L
                var count = input.read(buffer)
                while (count >= 0 && total + count <= MAX_IMPORT_FILE_BYTES) {
                    stopIfCancelled()
                    out.write(buffer, 0, count)
                    total += count
                    count = input.read(buffer)
                }
                return count < 0
            }
        }
    }

    private fun seal(
        stage: StageDb,
        id: Long,
        label: String,
        skippedRows: Int,
        isImport: Boolean,
        checksLinks: Boolean = true,
    ): StageResult {
        stage.finish()
        if (checksLinks && stage.hasBrokenLinks()) return StageResult.Refused(FileProblem.NotABackup)
        stage.ungroupUnknownGroups()
        val counts = stage.counts()
        val staged = Staged(
            id = id,
            label = label,
            counts = counts.toFileCounts(),
            skippedRows = skippedRows,
            overLimits = !isImport && counts.isOverLimits(),
        )
        picked = Picked(staged = staged, counts = counts, isImport = isImport)
        return StageResult.Ready(staged)
    }

    fun moment(): BackupMoment {
        val now = clock.instant()
        return BackupMoment.of(
            nowMillis = now.toEpochMilli(),
            utcToday = now.atOffset(ZoneOffset.UTC).toLocalDate(),
            localToday = now.atZone(clock.zone).toLocalDate(),
        )
    }

    private fun stamp(): ImportStamp {
        val now = clock.instant()
        return ImportStamp(
            moment = moment(),
            today = now.atZone(clock.zone).toLocalDate(),
            now = now.toEpochMilli(),
            newId = idGenerator,
        )
    }

    private fun sinkOf(stage: StageDb): BackupSink = BackupSink(clear = { stage.clear(it.kind) }, add = stage::add)
}

private fun megabytes(bytes: Long): Int = ((bytes + BYTES_PER_MB - 1) / BYTES_PER_MB).toInt()
