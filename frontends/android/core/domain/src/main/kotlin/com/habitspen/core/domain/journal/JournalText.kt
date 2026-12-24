package com.habitspen.core.domain.journal

import com.habitspen.core.model.INLINE_TAG
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.trimStartWhiteSpace
import com.habitspen.core.model.trimWhiteSpace

/** A stretch of an entry that looks the same all through. */
public data class JournalSpan(
    /** What is shown; a tag keeps its `#`. */
    val text: String,
    /** Between `**`. */
    val bold: Boolean,
    /** Between `*`. */
    val italic: Boolean,
    /** Between `__`. */
    val underline: Boolean,
    /** The tag without `#`, in lowercase, when this stretch is one. */
    val tag: String?,
)

/** A paragraph or a bullet of an entry. */
public sealed interface JournalBlock {
    /** Its text, in order. */
    public val spans: List<JournalSpan>

    /** Lines without a blank one between them, joined with a line break. */
    public data class Paragraph(override val spans: List<JournalSpan>) : JournalBlock

    /** A line that started with `- ` or `* `. */
    public data class Bullet(override val spans: List<JournalSpan>) : JournalBlock
}

/**
 * Reads an entry's stored text: `**bold**`, `*italic*`, `__underlined__`, bullets and `#tags`, and
 * nothing else (`stage-c-journal.md §2.1`; Flutter `parseJournalMarkdown`, line by line).
 */
public fun parseJournalText(markdown: String): List<JournalBlock> {
    val blocks = ArrayList<JournalBlock>()
    val paragraph = ArrayList<String>()
    fun endParagraph() {
        if (paragraph.isEmpty()) return
        blocks.add(JournalBlock.Paragraph(parseInline(paragraph.joinToString("\n"))))
        paragraph.clear()
    }
    for (line in markdown.replace(oldValue = "\r\n", newValue = "\n").split('\n')) {
        val start = line.trimStartWhiteSpace()
        when {
            start.isEmpty() -> endParagraph()

            isBulletStart(start) -> {
                endParagraph()
                blocks.add(JournalBlock.Bullet(parseInline(start.substring(BULLET_PREFIX))))
            }

            else -> paragraph.add(line)
        }
    }
    endParagraph()
    return blocks.toList()
}

internal const val BULLET_PREFIX: Int = 2

internal const val BOLD_BIT: Int = 1
internal const val ITALIC_BIT: Int = 2
internal const val UNDERLINE_BIT: Int = 4

/** Whether a line, spaces at its start already off, is a bullet. */
internal fun isBulletStart(start: String): Boolean = start.startsWith("- ") || start.startsWith("* ")

/** The spans of one paragraph or bullet. */
internal fun parseInline(input: String): List<JournalSpan> {
    val spans = ArrayList<JournalSpan>()
    InlineParser(spans).parse(input, style = 0)
    return spans.toList()
}

/** The three pairs of marks, `**` before `*`, which is its start. */
private enum class Marker(val text: String, val bit: Int) {
    BOLD("**", BOLD_BIT),
    UNDERLINE("__", UNDERLINE_BIT),
    ITALIC("*", ITALIC_BIT),
}

private class InlineParser(private val spans: MutableList<JournalSpan>) {

    fun parse(input: String, style: Int) {
        val plain = StringBuilder()
        var i = 0
        while (i < input.length) {
            val marker = Marker.entries.firstOrNull { input.startsWith(it.text, i) }
            i = if (marker == null) {
                plain.append(input[i])
                i + 1
            } else {
                takeMarker(input, i, marker, style, plain)
            }
        }
        addPlain(plain, style)
    }

    /** A mark with its partner opens a styled stretch; anything else stays as typed. */
    private fun takeMarker(input: String, at: Int, marker: Marker, style: Int, plain: StringBuilder): Int {
        val from = at + marker.text.length
        val end = findClosingMarker(input, from, marker)
        if (end > from) {
            val inner = input.substring(startIndex = from, endIndex = end)
            if (inner.trimWhiteSpace().isNotEmpty()) {
                addPlain(plain, style)
                parse(inner, style or marker.bit)
                return end + marker.text.length
            }
        }
        plain.append(marker.text)
        return from
    }

    private fun findClosingMarker(input: String, from: Int, marker: Marker): Int {
        var i = from
        while (i < input.length) {
            if (marker == Marker.ITALIC) {
                // A `**` pair is stepped over, so bold inside italic closes cleanly.
                if (input.startsWith(Marker.BOLD.text, i)) {
                    i += Marker.BOLD.text.length
                    continue
                }
                if (input[i] == '*' && i > from) return i
            } else if (input.startsWith(marker.text, i) && i > from) {
                return i
            }
            i++
        }
        return -1
    }

    /** Adds what was collected, with its tags told apart. */
    private fun addPlain(plain: StringBuilder, style: Int) {
        if (plain.isEmpty()) return
        val text = plain.toString()
        plain.clear()
        var last = 0
        for (match in INLINE_TAG.findAll(text)) {
            if (match.range.first > last) {
                val before = text.substring(startIndex = last, endIndex = match.range.first)
                add(before, style, tag = null)
            }
            add(match.value, style, tag = match.groupValues[1].foldCase())
            last = match.range.last + 1
        }
        if (last < text.length) add(text.substring(last), style, tag = null)
    }

    private fun add(text: String, style: Int, tag: String?) {
        spans.add(
            JournalSpan(
                text = text,
                bold = style and BOLD_BIT != 0,
                italic = style and ITALIC_BIT != 0,
                underline = style and UNDERLINE_BIT != 0,
                tag = tag,
            ),
        )
    }
}
