package com.habitspen.core.importer

import com.habitspen.core.model.foldCase
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

private const val END_SIGNATURE = 0x06054b50
private const val END_SIZE = 22
private const val END_COUNT_AT = 10
private const val END_DIRECTORY_SIZE_AT = 12
private const val END_DIRECTORY_START_AT = 16
private const val END_COMMENT_AT = 20
private const val MAX_COMMENT = 65_535
private const val ENTRY_SIGNATURE = 0x02014b50
private const val ENTRY_SIZE = 46
private const val ENTRY_FLAGS_AT = 8
private const val ENTRY_METHOD_AT = 10
private const val ENTRY_NAME_LENGTH_AT = 28
private const val ENTRY_EXTRA_LENGTH_AT = 30
private const val ENTRY_COMMENT_LENGTH_AT = 32
private const val MAX_ENTRIES = 1_024
private const val MAX_DIRECTORY = 1_048_576L
private const val ENCRYPTED = 1
private const val UNSIGNED_SHORT = 0xFFFF
private const val UNSIGNED_INT = 0xFFFF_FFFFL

/** The most the two CSV files may unpack to, counted from what comes out. */
private const val MAX_UNPACKED = 52_428_800L

/** A ZIP that unpacks to more than it may. */
internal class ZipTooBig : IOException()

/**
 * The two files of a Loop export inside [zip] (04b §5.6): the last `checkmarks.csv` and the last
 * `habits.csv`, names compared ignoring capitals, as Loop writes its top-level files last.
 */
internal class LoopZip private constructor(private val zip: ZipFile) : AutoCloseable {
    private var unpacked = 0L
    private val checkmarksEntry: ZipEntry?
    private val habitsEntry: ZipEntry?

    init {
        var checkmarks: ZipEntry? = null
        var habits: ZipEntry? = null
        for (entry in zip.entries()) {
            val name = entry.name.foldCase()
            when {
                entry.isDirectory -> Unit
                name.endsWith("checkmarks.csv") -> checkmarks = entry
                name.endsWith("habits.csv") -> habits = entry
            }
        }
        checkmarksEntry = checkmarks
        habitsEntry = habits
    }

    fun checkmarks(): InputStream? = checkmarksEntry?.let(::open)

    fun habits(): InputStream? = habitsEntry?.let(::open)

    override fun close() {
        zip.close()
    }

    private fun open(entry: ZipEntry): InputStream = object : FilterInputStream(zip.getInputStream(entry)) {
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }

        override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
            super.read(bytes, offset, length).also { if (it > 0) count(it) }
    }

    private fun count(bytes: Int) {
        unpacked += bytes
        if (unpacked > MAX_UNPACKED) throw ZipTooBig()
    }

    companion object {
        /** Null when the archive states or holds what isn't allowed: nothing is unpacked then. */
        fun open(file: File): LoopZip? {
            if (!RandomAccessFile(file, "r").use(::isAllowed)) return null
            return LoopZip(ZipFile(file, Charsets.ISO_8859_1))
        }

        // What the end record and the directory state is looked at before `ZipFile` reads them.
        private fun isAllowed(file: RandomAccessFile): Boolean {
            val tail = bytesAt(
                file,
                start = maxOf(a = 0, b = file.length() - END_SIZE - MAX_COMMENT),
                size = minOf(a = file.length(), b = (END_SIZE + MAX_COMMENT).toLong()).toInt(),
            )
            val end = endRecordIn(tail) ?: return false
            val count = tail.short(end + END_COUNT_AT)
            val size = tail.int(end + END_DIRECTORY_SIZE_AT)
            val start = tail.int(end + END_DIRECTORY_START_AT)
            val fits = count <= MAX_ENTRIES && size <= MAX_DIRECTORY && start + size <= file.length()
            return fits && isAllowedDirectory(bytesAt(file, start, size.toInt()))
        }

        // The last record whose comment ends where the file does.
        private fun endRecordIn(tail: ByteBuffer): Int? = (tail.limit() - END_SIZE downTo 0).firstOrNull {
            tail.getInt(it) == END_SIGNATURE && it + END_SIZE + tail.short(it + END_COMMENT_AT) == tail.limit()
        }

        // ZIP64 states its sizes as all ones, which the limits above already refuse.
        private fun isAllowedDirectory(directory: ByteBuffer): Boolean {
            var at = 0
            var entries = 0
            while (at < directory.limit()) {
                entries++
                if (entries > MAX_ENTRIES || !isAllowedEntry(directory, at)) return false
                at += ENTRY_SIZE + directory.short(at + ENTRY_NAME_LENGTH_AT) +
                    directory.short(at + ENTRY_EXTRA_LENGTH_AT) + directory.short(at + ENTRY_COMMENT_LENGTH_AT)
            }
            return true
        }

        private fun isAllowedEntry(directory: ByteBuffer, at: Int): Boolean {
            if (at + ENTRY_SIZE > directory.limit() || directory.getInt(at) != ENTRY_SIGNATURE) return false
            val method = directory.short(at + ENTRY_METHOD_AT)
            val isKnown = method == ZipEntry.STORED || method == ZipEntry.DEFLATED
            return isKnown && directory.short(at + ENTRY_FLAGS_AT) and ENCRYPTED == 0
        }

        private fun bytesAt(file: RandomAccessFile, start: Long, size: Int): ByteBuffer {
            val bytes = ByteArray(size)
            file.seek(start)
            file.readFully(bytes)
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        }

        private fun ByteBuffer.short(at: Int): Int = getShort(at).toInt() and UNSIGNED_SHORT

        private fun ByteBuffer.int(at: Int): Long = getInt(at).toLong() and UNSIGNED_INT
    }
}
