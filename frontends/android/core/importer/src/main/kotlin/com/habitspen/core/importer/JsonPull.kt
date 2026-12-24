package com.habitspen.core.importer

import java.io.Reader

private const val MAX_NESTING = 16
private const val BUFFER_SIZE = 8_192
private const val END = -1
private const val FIRST_PRINTABLE = 0x20
private const val HEX_RADIX = 16
private const val UNICODE_DIGITS = 4
private const val NUMBER_CEILING = 64
private const val LITERAL_CEILING = 5

/** The file is not JSON a Dart program would read, or is past a ceiling (04b §3.4). */
internal class JsonBroken : RuntimeException()

/** What the next value is. */
internal enum class JsonKind { OBJECT, ARRAY, STRING, NUMBER, TRUE, FALSE, NULL }

/**
 * Walks a JSON document token by token (04b §3.2, §3.4). Every ceiling is applied before the
 * memory is taken: a long text stops at its limit, and what nobody asked for is walked over
 * without being kept.
 */
internal class JsonPull(private val source: Reader) {
    private val buffer = CharArray(BUFFER_SIZE)
    private var length = 0
    private var position = 0
    private var depth = 0

    /** One leading byte order mark, as Dart's decoder skips it; a second one is broken JSON. */
    fun skipByteOrderMark() {
        if (peek() == BYTE_ORDER_MARK) position++
    }

    fun kind(): JsonKind {
        skipSpace()
        return when (val next = peek()) {
            '{'.code -> JsonKind.OBJECT
            '['.code -> JsonKind.ARRAY
            '"'.code -> JsonKind.STRING
            't'.code -> JsonKind.TRUE
            'f'.code -> JsonKind.FALSE
            'n'.code -> JsonKind.NULL
            else -> if (next == '-'.code || isDigit(next)) JsonKind.NUMBER else throw JsonBroken()
        }
    }

    fun enterObject() {
        enter('{')
    }

    fun enterArray() {
        enter('[')
    }

    /** The next member's name, or null when the object has ended. [isFirst] for the first. */
    fun nextName(isFirst: Boolean, maxLength: Int): String? {
        if (!nextItem(isFirst, '}')) return null
        skipSpace()
        val name = string(maxLength)
        skipSpace()
        expect(':')
        return name
    }

    /** True when the array holds another element. [isFirst] for the first. */
    fun nextElement(isFirst: Boolean): Boolean = nextItem(isFirst, ']')

    fun string(maxLength: Int): String {
        val out = StringBuilder()
        readString { unit ->
            if (out.length >= maxLength) throw JsonBroken()
            out.append(unit)
        }
        return asStored(out.toString())
    }

    /** The number's own characters, checked against RFC 8259. */
    fun number(): String {
        skipSpace()
        val out = StringBuilder()
        readNumber { unit ->
            if (out.length >= NUMBER_CEILING) throw JsonBroken()
            out.append(unit)
        }
        return out.toString()
    }

    /** Reads `true`, `false` or `null`. */
    fun literal(kind: JsonKind) {
        skipSpace()
        val word = when (kind) {
            JsonKind.TRUE -> "true"
            JsonKind.FALSE -> "false"
            JsonKind.NULL, JsonKind.OBJECT, JsonKind.ARRAY, JsonKind.STRING, JsonKind.NUMBER -> "null"
        }
        check(word.length <= LITERAL_CEILING)
        for (expected in word) expect(expected)
    }

    /** Walks over the next value, whatever it is, keeping nothing. */
    fun skipValue() {
        when (val kind = kind()) {
            JsonKind.OBJECT -> skipObject()
            JsonKind.ARRAY -> skipArray()
            JsonKind.STRING -> readString {}
            JsonKind.NUMBER -> readNumber {}
            JsonKind.TRUE, JsonKind.FALSE, JsonKind.NULL -> literal(kind)
        }
    }

    /** Only white space may follow the document. */
    fun expectEnd() {
        skipSpace()
        if (peek() != END) throw JsonBroken()
    }

    private fun skipObject() {
        enterObject()
        var isFirst = true
        while (nextItem(isFirst, '}')) {
            isFirst = false
            skipSpace()
            readString {}
            skipSpace()
            expect(':')
            skipValue()
        }
    }

    private fun skipArray() {
        enterArray()
        var isFirst = true
        while (nextElement(isFirst)) {
            isFirst = false
            skipValue()
        }
    }

    private fun enter(bracket: Char) {
        skipSpace()
        expect(bracket)
        depth++
        if (depth > MAX_NESTING) throw JsonBroken()
    }

    private fun nextItem(isFirst: Boolean, end: Char): Boolean {
        skipSpace()
        if (peek() == end.code) {
            position++
            depth--
            return false
        }
        if (!isFirst) {
            expect(',')
            skipSpace()
            if (peek() == end.code) throw JsonBroken()
        }
        return true
    }

    private inline fun readString(keep: (Char) -> Unit) {
        expect('"')
        while (true) {
            val unit = take()
            when {
                unit == '"' -> return
                unit == '\\' -> keep(escape())
                unit.code < FIRST_PRINTABLE -> throw JsonBroken()
                else -> keep(unit)
            }
        }
    }

    private fun escape(): Char = when (take()) {
        '"' -> '"'
        '\\' -> '\\'
        '/' -> '/'
        'b' -> '\b'
        'f' -> '\u000C'
        'n' -> '\n'
        'r' -> '\r'
        't' -> '\t'
        'u' -> unicodeUnit()
        else -> throw JsonBroken()
    }

    private fun unicodeUnit(): Char {
        var code = 0
        repeat(UNICODE_DIGITS) {
            val digit = Character.digit(take(), HEX_RADIX)
            if (digit < 0) throw JsonBroken()
            code = code * HEX_RADIX + digit
        }
        return code.toChar()
    }

    private inline fun readNumber(keep: (Char) -> Unit) {
        if (peek() == '-'.code) keep(take())
        if (peek() == '0'.code) keep(take()) else digits(keep)
        if (peek() == '.'.code) {
            keep(take())
            digits(keep)
        }
        if (peek() == 'e'.code || peek() == 'E'.code) {
            keep(take())
            if (peek() == '+'.code || peek() == '-'.code) keep(take())
            digits(keep)
        }
    }

    private inline fun digits(keep: (Char) -> Unit) {
        if (!isDigit(peek())) throw JsonBroken()
        while (isDigit(peek())) keep(take())
    }

    private fun isDigit(unit: Int): Boolean = unit >= '0'.code && unit <= '9'.code

    private fun skipSpace() {
        while (true) {
            val unit = peek()
            if (unit != ' '.code && unit != '\t'.code && unit != '\n'.code && unit != '\r'.code) return
            position++
        }
    }

    private fun peek(): Int {
        if (position == length && !fill()) return END
        return buffer[position].code
    }

    private fun take(): Char {
        if (peek() == END) throw JsonBroken()
        return buffer[position++]
    }

    private fun expect(expected: Char) {
        if (take() != expected) throw JsonBroken()
    }

    private fun fill(): Boolean {
        val read = source.read(buffer, 0, buffer.size)
        if (read <= 0) return false
        length = read
        position = 0
        return true
    }

    private companion object {
        const val BYTE_ORDER_MARK = 0xFEFF
    }
}

// Half of a surrogate pair is no character. Today's app's database keeps U+FFFD in its place, and
// so does this one (04b §3.1).
internal fun asStored(text: String): String {
    if (text.none { it.isSurrogate() }) return text
    val out = StringBuilder(text.length)
    var index = 0
    while (index < text.length) {
        val unit = text[index]
        val next = text.getOrNull(index + 1)
        if (unit.isHighSurrogate() && next != null && next.isLowSurrogate()) {
            out.append(unit).append(next)
            index += 2
        } else {
            out.append(if (unit.isSurrogate()) REPLACEMENT else unit)
            index++
        }
    }
    return out.toString()
}

private const val REPLACEMENT = '\uFFFD'
