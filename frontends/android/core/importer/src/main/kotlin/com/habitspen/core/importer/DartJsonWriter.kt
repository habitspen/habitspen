package com.habitspen.core.importer

private const val INDENT = "  "
private const val FIRST_PRINTABLE = 0x20
private const val HEX_DIGITS = "0123456789abcdef"
private const val HEX_SHIFT = 4
private const val HEX_MASK = 0xF

/**
 * Writes JSON in the layout of Dart's `JsonEncoder.withIndent('  ')`, so the same data gives the
 * same bytes as today's app (04b §3.1 item 4).
 *
 * A lone surrogate is written as `\udxxx`, which is what Dart's encoder does.
 */
internal class DartJsonWriter(private val out: Appendable) {
    private val filled = ArrayList<Boolean>()
    private var afterName = false

    fun beginObject() {
        open('{')
    }

    fun endObject() {
        close('}')
    }

    fun beginArray() {
        open('[')
    }

    fun endArray() {
        close(']')
    }

    fun name(name: String) {
        separate()
        quoted(name)
        out.append(": ")
        afterName = true
    }

    fun text(value: String?) {
        if (value == null) {
            literal("null")
        } else {
            separate()
            quoted(value)
        }
    }

    fun number(value: Long) {
        literal(value.toString())
    }

    fun bool(value: Boolean) {
        literal(if (value) "true" else "false")
    }

    fun nullValue() {
        literal("null")
    }

    private fun literal(word: String) {
        separate()
        out.append(word)
    }

    private fun open(bracket: Char) {
        separate()
        out.append(bracket)
        filled.add(false)
    }

    private fun close(bracket: Char) {
        if (filled.removeAt(filled.lastIndex)) newLine()
        out.append(bracket)
    }

    // What stands before a value or a name: nothing after a name, else the comma and the line.
    private fun separate() {
        if (afterName) {
            afterName = false
            return
        }
        if (filled.isEmpty()) return
        if (filled.last()) out.append(',')
        filled[filled.lastIndex] = true
        newLine()
    }

    private fun newLine() {
        out.append('\n')
        repeat(filled.size) { out.append(INDENT) }
    }

    private fun quoted(value: String) {
        out.append('"')
        var index = 0
        while (index < value.length) {
            val unit = value[index]
            val next = value.getOrNull(index + 1)
            if (unit.isHighSurrogate() && next != null && next.isLowSurrogate()) {
                out.append(unit).append(next)
                index += 2
            } else {
                escaped(unit)
                index++
            }
        }
        out.append('"')
    }

    private fun escaped(unit: Char) {
        when {
            unit == '"' -> out.append("\\\"")
            unit == '\\' -> out.append("\\\\")
            unit == '\b' -> out.append("\\b")
            unit == '\t' -> out.append("\\t")
            unit == '\n' -> out.append("\\n")
            unit == '\u000C' -> out.append("\\f")
            unit == '\r' -> out.append("\\r")
            unit.code < FIRST_PRINTABLE || unit.isSurrogate() -> unicodeEscape(unit.code)
            else -> out.append(unit)
        }
    }

    private fun unicodeEscape(code: Int) {
        out.append("\\u")
        for (shift in UNICODE_SHIFTS) {
            out.append(HEX_DIGITS[(code shr shift) and HEX_MASK])
        }
    }

    private companion object {
        val UNICODE_SHIFTS = intArrayOf(HEX_SHIFT * 3, HEX_SHIFT * 2, HEX_SHIFT, 0)
    }
}
