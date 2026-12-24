package com.habitspen.core.domain.journal

import com.habitspen.core.model.trimEndWhiteSpace
import com.habitspen.core.model.trimStartWhiteSpace
import com.habitspen.core.model.trimWhiteSpace

/** A way of writing that can be switched on. */
public enum class TextMark(internal val bit: Int) {
    /** `**bold**`. */
    BOLD(BOLD_BIT),

    /** `*italic*`. */
    ITALIC(ITALIC_BIT),

    /** `__underlined__`. */
    UNDERLINE(UNDERLINE_BIT),
}

/**
 * The writer's text: what is typed, without marks, and how each UTF-16 unit of it looks
 * (`stage-c-journal.md §2.3`; Flutter `JournalRichEditingController`). Two are equal when their
 * text and their styles are.
 */
public class RichText internal constructor(
    /** What the field shows; bullets keep their `- `. */
    public val text: String,
    private val styles: ByteArray,
) {
    init {
        require(styles.size == text.length) { "one style for each unit of the text" }
    }

    /** Whether the unit at [index] has [mark]. */
    public fun has(mark: TextMark, index: Int): Boolean = styles[index].toInt() and mark.bit != 0

    internal fun styleAt(index: Int): Int = styles[index].toInt()

    internal fun stylesCopy(): ByteArray = styles.copyOf()

    override fun equals(other: Any?): Boolean =
        this === other || (other is RichText && text == other.text && styles.contentEquals(other.styles))

    override fun hashCode(): Int = text.hashCode() * HASH_FACTOR + styles.contentHashCode()

    override fun toString(): String = "RichText(${text.length} units)"

    private companion object {
        const val HASH_FACTOR = 31
    }
}

/** Reads stored text into the writer's form: the marks become styles, bullets stay as typed. */
public fun richTextOf(markdown: String): RichText {
    val text = StringBuilder()
    val styles = StyleList()
    markdown.replace(oldValue = "\r\n", newValue = "\n").split('\n').forEachIndexed { number, line ->
        if (number > 0) {
            text.append('\n')
            styles.add(style = 0, count = 1)
        }
        val start = line.trimStartWhiteSpace()
        val isBullet = isBulletStart(start)
        val prefix = if (isBullet) line.length - start.length + BULLET_PREFIX else 0
        text.append(line, 0, prefix)
        styles.add(style = 0, count = prefix)
        for (span in parseInline(if (isBullet) start.substring(BULLET_PREFIX) else line)) {
            text.append(span.text)
            styles.add(style = styleOf(span), count = span.text.length)
        }
    }
    return RichText(text.toString(), styles.toByteArray())
}

/**
 * The stored form: neighbours with the same style share one pair of marks, spaces at their ends
 * stay outside, and a bullet's `- ` stays in front.
 */
public fun RichText.toMarkdown(): String {
    val out = StringBuilder()
    var lineStart = 0
    while (lineStart <= text.length) {
        val lineBreak = text.indexOf('\n', lineStart)
        val lineEnd = if (lineBreak == -1) text.length else lineBreak
        if (lineStart > 0) out.append('\n')
        appendLine(out = out, start = lineStart, end = lineEnd)
        if (lineBreak == -1) break
        lineStart = lineBreak + 1
    }
    return out.toString()
}

/** Whether everything from [start] to [end] has [mark]; line breaks don't count. */
public fun RichText.has(mark: TextMark, start: Int, end: Int): Boolean {
    var sawText = false
    for (i in rangeOf(start, end)) {
        if (text[i] == '\n') continue
        sawText = true
        if (!has(mark, i)) return false
    }
    return sawText
}

/**
 * A tap on a mark's button with a selection: removed if all of it has the mark, else set for all.
 * With only a cursor nothing changes here; the writer switches what is typed next.
 */
public fun RichText.toggled(mark: TextMark, start: Int, end: Int): RichText {
    val range = rangeOf(start, end)
    if (range.isEmpty()) return this
    val isOn = has(mark, start, end)
    val next = stylesCopy()
    for (i in range) {
        if (text[i] == '\n') continue
        val style = next[i].toInt()
        next[i] = (if (isOn) style and mark.bit.inv() else style or mark.bit).toByte()
    }
    return RichText(text, next)
}

/**
 * The text after typing turned it into [newText]. What is new gets the [typing] marks. If none are
 * on and it replaces something, it looks like the first unit it replaced, which is how autocorrect
 * keeps a bold word bold. A new line has no style.
 */
public fun RichText.typed(newText: String, typing: Set<TextMark>): RichText {
    if (newText == text) return this
    val change = differenceTo(newText)
    val active = typing.fold(0) { bits, mark -> bits or mark.bit }
    val fill = if (change.removed > 0 && change.prefix < text.length && active == 0) styleAt(change.prefix) else active
    val next = ByteArray(newText.length)
    val old = stylesCopy()
    old.copyInto(next, destinationOffset = 0, startIndex = 0, endIndex = change.prefix)
    for (i in change.prefix until change.prefix + change.inserted) {
        next[i] = if (newText[i] == '\n') 0 else fill.toByte()
    }
    old.copyInto(
        next,
        destinationOffset = change.prefix + change.inserted,
        startIndex = text.length - change.suffix,
        endIndex = text.length,
    )
    return RichText(newText, next)
}

/** Whether what [typed] would add ends with a new line, which switches all marks off. */
public fun RichText.endsWithNewLine(newText: String): Boolean {
    val change = differenceTo(newText)
    return change.inserted > 0 && newText[change.prefix + change.inserted - 1] == '\n'
}

/** The marks a cursor at [cursor] takes: those before it, none at the start of a line. */
public fun RichText.marksBefore(cursor: Int): Set<TextMark> {
    val at = cursor.coerceIn(minimumValue = 0, maximumValue = text.length)
    if (at == 0 || text[at - 1] == '\n') return emptySet()
    return TextMark.entries.filterTo(LinkedHashSet()) { has(it, at - 1) }
}

private class Difference(val prefix: Int, val suffix: Int, val removed: Int, val inserted: Int)

/** Where [newText] differs from the text, compared from both ends. */
private fun RichText.differenceTo(newText: String): Difference {
    val shorter = minOf(a = text.length, b = newText.length)
    var prefix = 0
    while (prefix < shorter && text[prefix] == newText[prefix]) prefix++
    var suffix = 0
    while (suffix < shorter - prefix && text[text.length - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
    return Difference(
        prefix = prefix,
        suffix = suffix,
        removed = text.length - prefix - suffix,
        inserted = newText.length - prefix - suffix,
    )
}

private fun RichText.rangeOf(start: Int, end: Int): IntRange {
    val from = minOf(a = start, b = end).coerceIn(minimumValue = 0, maximumValue = text.length)
    val to = maxOf(a = start, b = end).coerceIn(minimumValue = 0, maximumValue = text.length)
    return from until to
}

private fun RichText.appendLine(out: StringBuilder, start: Int, end: Int) {
    if (start >= end) return
    val line = text.substring(startIndex = start, endIndex = end)
    val trimmed = line.trimStartWhiteSpace()
    var i = start
    if (isBulletStart(trimmed)) {
        val prefix = line.length - trimmed.length + BULLET_PREFIX
        out.append(line, 0, prefix)
        i += prefix
    }
    while (i < end) {
        val style = styleAt(i)
        var j = i + 1
        while (j < end && styleAt(j) == style) j++
        appendRun(out, text.substring(startIndex = i, endIndex = j), style)
        i = j
    }
}

private fun appendRun(out: StringBuilder, run: String, style: Int) {
    val core = run.trimWhiteSpace()
    if (style == 0 || core.isEmpty()) {
        out.append(run)
        return
    }
    out.append(run, 0, run.length - run.trimStartWhiteSpace().length)
    val marks = TextMark.entries.filter { style and it.bit != 0 }
    marks.forEach { out.append(markText(it)) }
    out.append(core)
    marks.asReversed().forEach { out.append(markText(it)) }
    out.append(run, run.trimEndWhiteSpace().length, run.length)
}

private fun markText(mark: TextMark): String = when (mark) {
    TextMark.BOLD -> "**"
    TextMark.ITALIC -> "*"
    TextMark.UNDERLINE -> "__"
}

private fun styleOf(span: JournalSpan): Int = (if (span.bold) BOLD_BIT else 0) or
    (if (span.italic) ITALIC_BIT else 0) or
    (if (span.underline) UNDERLINE_BIT else 0)

/** A growing byte array, one style for each unit. */
private class StyleList {
    private var bytes = ByteArray(INITIAL_SIZE)
    private var size = 0

    fun add(style: Int, count: Int) {
        if (size + count > bytes.size) bytes = bytes.copyOf(maxOf(a = bytes.size * 2, b = size + count))
        bytes.fill(style.toByte(), fromIndex = size, toIndex = size + count)
        size += count
    }

    fun toByteArray(): ByteArray = bytes.copyOf(size)

    private companion object {
        const val INITIAL_SIZE = 64
    }
}
