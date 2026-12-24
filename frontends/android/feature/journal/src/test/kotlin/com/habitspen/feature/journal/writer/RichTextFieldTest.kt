package com.habitspen.feature.journal.writer

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.habitspen.core.domain.journal.TextMark
import com.habitspen.core.domain.journal.richTextOf
import com.habitspen.core.domain.journal.toMarkdown
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The writer's field (J-05, `stage-c-journal.md §2.3`). */
class RichTextFieldTest {

    private fun field(markdown: String = ""): RichField {
        val rich = richTextOf(markdown)
        return RichField(rich, TextRange(rich.text.length))
    }

    private fun RichField.type(text: String): RichField {
        var field = this
        for (letter in text) {
            val at = field.selection.min
            val next = field.rich.text.replaceRange(
                startIndex = at,
                endIndex = field.selection.max,
                replacement = letter.toString(),
            )
            field = field.edited(TextFieldValue(next, TextRange(at + 1)))
        }
        return field
    }

    private fun RichField.at(start: Int, end: Int = start): RichField =
        edited(TextFieldValue(rich.text, TextRange(start, end)))

    private fun RichField.stored(): String = rich.toMarkdown()

    @Test
    fun `typing with a mark on writes it, and switching it off stops`() {
        val typed = field().type("a ").toggled(TextMark.BOLD).type("bold").toggled(TextMark.BOLD).type(" word")

        assertEquals(expected = "a **bold** word", actual = typed.stored())
    }

    @Test
    fun `a selection takes a mark and loses it again`() {
        val bold = field("one two").at(start = 0, end = 3).toggled(TextMark.BOLD)

        assertEquals(expected = "**one** two", actual = bold.stored())
        assertTrue(bold.isOn(TextMark.BOLD))
        assertEquals(expected = "one two", actual = bold.toggled(TextMark.BOLD).stored())
    }

    @Test
    fun `the Enter key's line replaces a selection and switches the marks off`() {
        val replaced = field("one two").at(start = 3, end = 4).withNewLine()
        val after = field().toggled(TextMark.BOLD).type("one").withNewLine().type("two")

        assertEquals(expected = "one\ntwo", actual = replaced.stored())
        assertEquals(expected = TextRange(4), actual = replaced.selection)
        assertEquals(expected = "**one**\ntwo", actual = after.stored())
    }

    @Test
    fun `a new line switches the marks off`() {
        val typed = field().toggled(TextMark.ITALIC).type("one\ntwo")

        assertEquals(expected = "*one*\ntwo", actual = typed.stored())
        assertFalse(typed.isOn(TextMark.ITALIC))
    }

    @Test
    fun `the cursor takes the marks before it, but not the first time it is placed`() {
        val chosen = field("**bold** plain").toggled(TextMark.UNDERLINE).at(2)
        assertTrue(chosen.isOn(TextMark.UNDERLINE))

        val moved = chosen.at(4)

        assertTrue(moved.isOn(TextMark.BOLD))
        assertFalse(moved.isOn(TextMark.UNDERLINE))
        assertFalse(moved.at(8).isOn(TextMark.BOLD))
    }

    @Test
    fun `a corrected bold word stays bold`() {
        val field = field("**teh** end")

        val corrected = field.edited(TextFieldValue("the end", TextRange(3)))

        assertEquals(expected = "**the** end", actual = corrected.stored())
    }

    @Test
    fun `a hashtag gets a space only where one is missing`() {
        assertEquals(expected = "#", actual = field().withHash().rich.text)
        assertEquals(expected = "day #", actual = field("day").withHash().rich.text)
        assertEquals(
            expected = "day #",
            actual = field("day ").type("").withHash().rich.text.replace(oldValue = "  ", newValue = " "),
        )
        assertEquals(expected = TextRange(5), actual = field("day").withHash().selection)
    }

    @Test
    fun `an emoji stays whole when text is typed around it`() {
        val typed = field("**a 😀 b**").at(4).edited(TextFieldValue("a 😀! b", TextRange(5)))

        assertEquals(expected = "a 😀! b", actual = typed.rich.text)
    }

    @Test
    fun `several pasted lines take the marks that are on, and then they are off`() {
        val on = field("a ").toggled(TextMark.BOLD)

        val pasted = on.edited(TextFieldValue("a one\ntwo\n", TextRange(10)))

        assertEquals(expected = "a **one**\n**two**\n", actual = pasted.stored())
        assertFalse(pasted.isOn(TextMark.BOLD))
    }

    @Test
    fun `what the keyboard is composing is passed on to the field`() {
        val composing = field().edited(
            TextFieldValue(text = "hel", selection = TextRange(3), composition = TextRange(start = 0, end = 3)),
        )

        assertEquals(expected = TextRange(start = 0, end = 3), actual = composing.value.composition)
        val done = composing.edited(TextFieldValue("hel", TextRange(3)))
        assertEquals(expected = null, actual = done.value.composition)
    }

    @Test
    fun `a selection over two lines marks both, each on its own`() {
        val marked = field("one\ntwo").at(start = 0, end = 7).toggled(TextMark.ITALIC)

        assertEquals(expected = "*one*\n*two*", actual = marked.stored())
        assertTrue(marked.isOn(TextMark.ITALIC))
    }
}
