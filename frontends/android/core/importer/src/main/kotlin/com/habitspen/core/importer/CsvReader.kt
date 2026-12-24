package com.habitspen.core.importer

import com.habitspen.core.model.trimWhiteSpace
import java.io.Reader

private const val END = -1
private const val NOTHING_READ = -2
private const val BYTE_ORDER_MARK = 0xFEFF

/** A CSV file with more columns than the ceiling of 04b §3.4. */
internal class CsvTooWide : RuntimeException()

/**
 * Today's app's CSV parser (`parseCsvRows`, RFC 4180), read one row at a time. A cell keeps its
 * first [maxCellChars] units and drops the rest; a row of blank cells is skipped.
 */
internal class CsvReader(source: Reader, private val maxColumns: Int, private val maxCellChars: Int) {
    private val input = source.buffered()
    private var ahead = NOTHING_READ
    private var isStarted = false

    /** The next row with something in it, or null at the end of the text. */
    fun nextRow(): List<String>? {
        if (!isStarted) {
            isStarted = true
            if (peek() == BYTE_ORDER_MARK) read()
        }
        var row = readRow()
        while (row != null && row.all { it.trimWhiteSpace().isEmpty() }) row = readRow()
        return row
    }

    private fun readRow(): List<String>? {
        val row = Row()
        var next = read()
        while (next != END) {
            if (take(next.toChar(), row)) return row.cells
            next = read()
        }
        return row.atEnd()
    }

    // True when [next] ends the row.
    private fun take(next: Char, row: Row): Boolean {
        if (row.isQuoted) {
            takeQuoted(next, row)
            return false
        }
        when (next) {
            '"' -> row.isQuoted = true

            ',' -> row.endCell()

            '\r', '\n' -> {
                if (next == '\r' && peek() == '\n'.code) read()
                row.endCell()
            }

            else -> row.append(next)
        }
        return next == '\r' || next == '\n'
    }

    private fun takeQuoted(next: Char, row: Row) {
        when {
            next != '"' -> row.append(next)

            peek() == '"'.code -> {
                read()
                row.append('"')
            }

            else -> row.isQuoted = false
        }
    }

    private fun read(): Int {
        val next = peek()
        ahead = NOTHING_READ
        return next
    }

    private fun peek(): Int {
        if (ahead == NOTHING_READ) ahead = input.read()
        return ahead
    }

    private inner class Row {
        private val kept = ArrayList<String>()
        val cells: List<String> get() = kept
        var isQuoted = false
        private val cell = StringBuilder()

        // U+0000 is in no text the app can keep.
        fun append(char: Char) {
            if (char != '\u0000' && cell.length < maxCellChars) cell.append(char)
        }

        fun endCell() {
            if (kept.size >= maxColumns) throw CsvTooWide()
            // A cut must not leave half of a character.
            if (cell.isNotEmpty() && cell.last().isHighSurrogate()) cell.setLength(cell.length - 1)
            kept.add(cell.toString())
            cell.setLength(0)
        }

        fun atEnd(): List<String>? {
            if (cell.isEmpty() && cells.isEmpty()) return null
            endCell()
            return cells
        }
    }
}
