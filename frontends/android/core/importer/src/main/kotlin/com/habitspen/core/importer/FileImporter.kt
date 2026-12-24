package com.habitspen.core.importer

import com.habitspen.core.model.MissingData
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.trimWhiteSpace
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.zip.ZipException

private const val CSV_MAX_COLUMNS = 64
private const val CSV_MAX_CELL = 200_000
private const val LEAD_CEILING = 1_048_576
private const val BYTE_ORDER_MARK = '\uFEFF'
private const val END = -1

/**
 * True when the file begins, after white space, with `{`: a Habits Pen JSON file, which is read
 * straight from where it is (04b §5.1). Anything else is copied to the cache first.
 */
public fun startsLikeJson(input: InputStream): Boolean {
    val reader = InputStreamReader(input, Charsets.UTF_8)
    return firstMark(reader) == '{'.code
}

// The first unit that isn't white space, or END.
private fun firstMark(reader: Reader): Int {
    var next = reader.read()
    var seen = 0
    while (next != END && seen < LEAD_CEILING && isBlank(next.toChar())) {
        next = reader.read()
        seen++
    }
    return next
}

private fun isBlank(char: Char): Boolean = char == BYTE_ORDER_MARK || char.toString().trimWhiteSpace().isEmpty()

/** Reads a picked file into an [ImportSink], deciding what it is as today's app does (04b §5.1). */
public class FileImporter(private val sink: ImportSink, private val stamp: ImportStamp) {
    /** A Habits Pen JSON file. */
    public fun readJson(input: InputStream, onRow: () -> Unit = {}): ImportRead =
        readJsonImport(input, sink, stamp, onRow)

    /** Any other file: a Loop ZIP or a CSV file, already copied to [file]. */
    public fun readFile(file: File, onRow: () -> Unit = {}): ImportRead = try {
        if (isZip(file)) readZip(file, onRow) else readCsv(file, onRow)
    } catch (_: CharacterCodingException) {
        refused(ImportProblem.Unreadable)
    } catch (_: CsvTooWide) {
        refused(ImportProblem.Unreadable)
    } catch (_: ZipException) {
        refused(ImportProblem.Unreadable)
    } catch (_: ZipTooBig) {
        refused(ImportProblem.Unreadable)
    } catch (_: IOException) {
        refused(ImportProblem.SourceFailed)
    }

    // `PK` and a third byte of 3 or 5, in a file of at least four bytes.
    private fun isZip(file: File): Boolean = file.inputStream().use { input ->
        val start = ByteArray(ZIP_MARK_SIZE)
        val isLongEnough = input.read(start) == ZIP_MARK_SIZE
        isLongEnough && start[0] == 'P'.code.toByte() && start[1] == 'K'.code.toByte() &&
            start[2] in ZIP_THIRD_BYTES
    }

    private fun readZip(file: File, onRow: () -> Unit): ImportRead {
        val zip = LoopZip.open(file) ?: return refused(ImportProblem.Unreadable)
        return zip.use { loop ->
            val checkmarks = loop.checkmarks() ?: return refused(ImportProblem.NoCheckmarksInZip)
            // Loop's files are read even with a bad byte in them, as today's app reads them.
            checkmarks.bufferedReader().use { days ->
                LoopImport(sink, stamp).read(days, habitsFile = loop.habits()?.bufferedReader(), onRow)
            }
        }
    }

    private fun readCsv(file: File, onRow: () -> Unit): ImportRead {
        val firstLine = strictReader(file).use { firstLineOf(it) }.foldCase()
        val isLoop = firstLine.startsWith("date,") && "habit," !in firstLine && "body" !in firstLine
        return strictReader(file).use { reader ->
            if (isLoop) LoopImport(sink, stamp).read(reader, habitsFile = null, onRow) else readOwnCsv(reader, onRow)
        }
    }

    private fun readOwnCsv(reader: Reader, onRow: () -> Unit): ImportRead {
        val rows = CsvReader(reader, maxColumns = CSV_MAX_COLUMNS, maxCellChars = CSV_MAX_CELL)
        val header = rows.nextRow()
        val first = if (header == null) null else rows.nextRow()
        if (header == null || first == null) return refused(ImportProblem.NoData(MissingData.CSV_ROWS))
        val columns = columnsOf(header)
        return when {
            "date" !in columns -> refused(ImportProblem.UnknownColumns)
            "body" in columns -> JournalCsvImport(columns, sink, stamp).read(first, rows, onRow)
            "habit" in columns -> HabitsCsvImport(columns, sink, stamp).read(first, rows, onRow)
            else -> refused(ImportProblem.UnknownColumns)
        }
    }

    // Dart refuses a file with one bad byte.
    private fun strictReader(file: File): Reader {
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        return InputStreamReader(file.inputStream(), decoder).buffered()
    }

    // The first line of the text with the white space at its start gone.
    private fun firstLineOf(reader: Reader): String {
        val line = StringBuilder()
        var next = firstMark(reader)
        while (next != END && next != '\n'.code && line.length < LEAD_CEILING) {
            line.append(next.toChar())
            next = reader.read()
        }
        return line.toString().removeSuffix("\r")
    }
}

private const val ZIP_MARK_SIZE = 4
private val ZIP_THIRD_BYTES = byteArrayOf(3, 5)
