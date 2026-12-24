package com.habitspen.core.importer

private const val BYTE_ORDER_MARK = '\uFEFF'
private const val LINE_END = "\r\n"

// A cell that starts with one of these would be read as a formula by a spreadsheet.
private const val FORMULA_STARTS = "=+-@\t\r\n"
private const val NEEDS_QUOTES = ",\"\r\n"

/** Writes CSV as today's app does (04b §4): a byte-order mark, then CRLF after every line. */
public class CsvWriter(private val out: Appendable) {
    /** The first line, behind the byte-order mark; call once, before [line]. */
    public fun header(cells: List<String>) {
        out.append(BYTE_ORDER_MARK)
        line(cells)
    }

    /** One row. */
    public fun line(cells: List<String>) {
        for ((index, cell) in cells.withIndex()) {
            if (index > 0) out.append(',')
            out.append(escapeCell(asStored(cell)))
        }
        out.append(LINE_END)
    }
}

internal fun escapeCell(value: String): String {
    val isFormula = value.isNotEmpty() && value.first() in FORMULA_STARTS
    val safe = if (isFormula) "'$value" else value
    if (safe.none { it in NEEDS_QUOTES }) return safe
    return "\"" + safe.replace(oldValue = "\"", newValue = "\"\"") + "\""
}
