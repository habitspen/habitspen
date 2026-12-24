package com.habitspen.feature.settings.data

import android.content.ContentResolver
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * The files a person picked, by their address. Whatever a storage app throws comes out as an
 * [IOException]: a file that can't be written or read.
 */
internal class Documents(
    private val openOut: (String) -> OutputStream?,
    private val openIn: (String) -> InputStream?,
    private val sizeOf: (String) -> Long?,
    private val remove: (String) -> Unit,
) {
    /** To write the file anew; the caller closes it. */
    fun output(uri: String): OutputStream = asFile { openOut(uri) }

    /** The file from its start; the caller closes it. */
    fun input(uri: String): InputStream = asFile { openIn(uri) }

    /** How big the storage app says the file is, when it says. */
    fun size(uri: String): Long? = try {
        sizeOf(uri)
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: UnsupportedOperationException) {
        null
    }

    /** Takes a half-written file away, where the storage app allows it. */
    fun delete(uri: String) {
        try {
            remove(uri)
        } catch (_: IOException) {
            // Not allowed or already gone: the person was told the save failed.
        } catch (_: SecurityException) {
            // As above.
        } catch (_: IllegalArgumentException) {
            // As above.
        } catch (_: UnsupportedOperationException) {
            // As above.
        }
    }

    private fun <T : Any> asFile(open: () -> T?): T = try {
        open() ?: throw IOException("The storage app gave no file")
    } catch (refused: SecurityException) {
        throw IOException(refused)
    } catch (unknown: IllegalArgumentException) {
        throw IOException(unknown)
    } catch (unsupported: UnsupportedOperationException) {
        throw IOException(unsupported)
    }

    companion object {
        fun of(resolver: ContentResolver): Documents = Documents(
            openOut = { resolver.openOutputStream(it.toUri(), "wt") },
            openIn = { resolver.openInputStream(it.toUri()) },
            sizeOf = { resolver.sizeOfDocument(it) },
            remove = { DocumentsContract.deleteDocument(resolver, it.toUri()) },
        )
    }
}

private fun ContentResolver.sizeOfDocument(uri: String): Long? =
    query(uri.toUri(), arrayOf(OpenableColumns.SIZE), null, null, null)?.use { row ->
        if (row.moveToFirst() && !row.isNull(0)) row.getLong(0) else null
    }
