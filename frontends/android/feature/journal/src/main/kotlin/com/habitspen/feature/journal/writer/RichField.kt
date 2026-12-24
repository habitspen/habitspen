package com.habitspen.feature.journal.writer

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.habitspen.core.domain.journal.RichText
import com.habitspen.core.domain.journal.TextMark
import com.habitspen.core.domain.journal.endsWithNewLine
import com.habitspen.core.domain.journal.has
import com.habitspen.core.domain.journal.marksBefore
import com.habitspen.core.domain.journal.toggled
import com.habitspen.core.domain.journal.typed

/**
 * The body as the writer's field holds it: its text and styles, the cursor, and the marks the next
 * typing gets (`stage-c-journal.md §2.3`). Each change gives a new one.
 */
@Immutable
internal data class RichField(
    val rich: RichText,
    val selection: TextRange,
    /** What the keyboard is still composing. */
    val composition: TextRange? = null,
    val typing: Set<TextMark> = emptySet(),
    /** The cursor has been put somewhere since the field was made. */
    val hadCursor: Boolean = false,
) {
    val value: TextFieldValue get() = TextFieldValue(rich.text, selection, composition)

    /** This after the field reported [next]: typing, or only the cursor moving. */
    fun edited(next: TextFieldValue): RichField {
        if (next.text == rich.text) return moved(next)
        val marks = if (rich.endsWithNewLine(next.text)) emptySet() else typing
        return RichField(
            rich = rich.typed(next.text, typing),
            selection = next.selection,
            composition = next.composition,
            typing = marks,
            hadCursor = true,
        )
    }

    /**
     * The cursor takes the marks of the character before it. The first time it is put somewhere, the
     * marks stay as they were.
     */
    private fun moved(next: TextFieldValue): RichField {
        if (next.selection == selection) return copy(composition = next.composition)
        val marks = if (hadCursor && next.selection.collapsed) rich.marksBefore(next.selection.start) else typing
        return copy(selection = next.selection, composition = next.composition, typing = marks, hadCursor = true)
    }

    /** Whether the button of [mark] is lit. */
    fun isOn(mark: TextMark): Boolean = if (selection.collapsed) {
        mark in typing
    } else {
        rich.has(mark = mark, start = selection.start, end = selection.end)
    }

    /** A tap on the button of [mark]: the selection changes, or what is typed next. */
    fun toggled(mark: TextMark): RichField = if (selection.collapsed) {
        copy(typing = if (mark in typing) typing - mark else typing + mark)
    } else {
        copy(rich = rich.toggled(mark = mark, start = selection.start, end = selection.end))
    }

    /** A new line where the cursor or the selection is, as if it had been typed. */
    fun withNewLine(): RichField {
        val text = rich.text.replaceRange(startIndex = selection.min, endIndex = selection.max, replacement = "\n")
        return edited(TextFieldValue(text, TextRange(selection.min + 1)))
    }

    /** `#` at the cursor, with a space before it unless there is white space or nothing there. */
    fun withHash(): RichField {
        val start = selection.min
        val spaced = start > 0 && !rich.text[start - 1].isWhitespace()
        val hash = if (spaced) " #" else "#"
        val text = rich.text.replaceRange(startIndex = start, endIndex = selection.max, replacement = hash)
        return copy(
            rich = rich.typed(text, typing),
            selection = TextRange(start + hash.length),
            composition = null,
            hadCursor = true,
        )
    }
}
