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

/*
 * The writer's buttons put asterisks side by side: `***Wow***` is bold and italic, `*a***b**` is
 * italic "a" followed by bold "b". The rules below read such runs; today's app
 * (`journal_markdown.dart`) and the website (`markdown.ts`) follow the same ones, and all three
 * are tested with `shared/journal-format-cases.json`.
 */

/** Three asterisks open bold and italic together. */
private const val BOTH_STARS = 3

/** Two asterisks open or close bold. */
private const val BOLD_STARS = 2

/** A very long row of asterisks stays quick to read when no more than these are counted. */
private const val STARS_COUNTED = 4

/** The mark that starts at [at], if one does. */
private fun markerAt(input: String, at: Int): Marker? = if (opensItalicFirst(input, at)) {
    Marker.ITALIC
} else {
    Marker.entries.firstOrNull { input.startsWith(it.text, at) }
}

/** How many asterisks stand side by side from [at] on, counted up to [STARS_COUNTED]: the rules need no more. */
private fun starsAt(input: String, at: Int): Int {
    var end = at
    while (end < input.length && end < at + STARS_COUNTED && input[end] == '*') end++
    return end - at
}

private fun isSpaceAt(input: String, at: Int): Boolean =
    input.substring(startIndex = at, endIndex = at + 1).trimWhiteSpace().isEmpty()

/** Whether the `***` at [at] is italic around bold, as in `***a** b*`: the next asterisks close the bold alone. */
private fun opensItalicFirst(input: String, at: Int): Boolean {
    if (starsAt(input, at) != BOTH_STARS) return false
    val next = input.indexOf('*', at + BOTH_STARS)
    return next != -1 && starsAt(input, next) == BOLD_STARS
}

/**
 * Whether the `**` at [at], inside italic, ends one italic stretch and starts the next, as in
 * `*a**__b__*`: no spaces around it and `__` on one side only.
 */
private fun splitsItalic(input: String, at: Int): Boolean {
    val after = at + BOLD_STARS
    if (at == 0 || after >= input.length) return false
    if (isSpaceAt(input, at - 1) || isSpaceAt(input, after)) return false
    val underline = Marker.UNDERLINE.text
    val underlineBefore = at >= underline.length && input.startsWith(underline, at - underline.length)
    return underlineBefore != input.startsWith(underline, after)
}

/**
 * Where the `**` that closes bold starts. If italic was opened inside, the first asterisk of a run
 * of three or more closes that italic.
 */
private fun findClosingBold(input: String, from: Int): Int {
    var italicOpen = false
    var i = from
    while (i < input.length) {
        val stars = starsAt(input, i)
        when {
            stars == 1 -> italicOpen = !italicOpen && i + 1 < input.length && !isSpaceAt(input, i + 1)
            stars >= BOTH_STARS && italicOpen -> return i + 1
            stars >= BOLD_STARS && i > from -> return i
        }
        i++
    }
    return -1
}

/** Whether the run of [stars] asterisks at [at] ends the italic, [boldOpen] telling what was opened inside it. */
private fun endsItalic(input: String, at: Int, stars: Int, boldOpen: Boolean): Boolean = when (stars) {
    0 -> false
    1 -> true
    BOLD_STARS -> !boldOpen && splitsItalic(input, at)
    else -> true
}

/** Where the `*` that closes italic stands. A `**` pair is bold inside the italic and is stepped over. */
private fun findClosingItalic(input: String, from: Int): Int {
    var boldOpen = false
    var i = from
    while (i < input.length) {
        val stars = starsAt(input, i)
        when {
            i > from && endsItalic(input, i, stars, boldOpen) ->
                return if (boldOpen && stars >= BOTH_STARS) i + BOLD_STARS else i

            stars >= BOLD_STARS -> {
                boldOpen = !boldOpen
                i += BOLD_STARS
            }

            else -> i++
        }
    }
    return -1
}

private class InlineParser(private val spans: MutableList<JournalSpan>) {

    fun parse(input: String, style: Int) {
        val plain = StringBuilder()
        var i = 0
        while (i < input.length) {
            val marker = markerAt(input, i)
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
        val end = when (marker) {
            Marker.BOLD -> findClosingBold(input, from)
            Marker.UNDERLINE -> input.indexOf(marker.text, from + 1)
            Marker.ITALIC -> findClosingItalic(input, from)
        }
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
