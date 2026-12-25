package com.habitspen.feature.auth.login

import com.habitspen.core.data.FileResult
import com.habitspen.core.data.HabitStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

private const val CHUNK = 64 * 1024

/** The file picked for a backup: how to write it, read it back and take it away. */
internal class BackupTarget(val output: () -> OutputStream?, val input: () -> InputStream?, val delete: () -> Unit)

/**
 * Writes a backup of the phone into [target] and reads it back: true only of a file that holds what
 * was written, or one that the storage app won't let be read back (04b §2). A half file is deleted.
 */
internal suspend fun saveBackup(store: HabitStore, target: BackupTarget, io: CoroutineDispatcher): Boolean =
    withContext(io) {
        val isKept = try {
            val written = target.output()?.use { store.backups.save(it) }
            written is FileResult.Written && holds(target, written)
        } catch (_: IOException) {
            false
        }
        if (!isKept) deleteQuietly(target)
        isKept
    }

private fun CoroutineScope.holds(target: BackupTarget, written: FileResult.Written): Boolean = try {
    val digest = MessageDigest.getInstance("SHA-256")
    var length = 0L
    target.input()?.use {
        val chunk = ByteArray(CHUNK)
        var read = it.read(chunk)
        while (read >= 0) {
            ensureActive()
            digest.update(chunk, 0, read)
            length += read
            read = it.read(chunk)
        }
        val sha256 = digest.digest().joinToString("") { byte -> "%02x".format(Locale.ROOT, byte) }
        length == written.bytes && sha256 == written.sha256
    } ?: true
} catch (_: IOException) {
    true
}

private fun deleteQuietly(target: BackupTarget) {
    try {
        target.delete()
    } catch (_: IOException) {
        // Not allowed or already gone: the person is told the save failed.
    }
}
