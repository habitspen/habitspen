package com.habitspen.core.domain.journal

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import kotlin.random.Random
import kotlin.test.Test

private val BOLD = setOf(TextMark.BOLD)

/** J-04: writing with marks, from Flutter's `journal_markdown_test.dart`. */
public class RichTextTest {

    @Test
    public fun `stored marks become styles and come back as they were`() {
        val markdown = "Hello **bold** *italic* __under__ **__both__** #focus"
        val rich = richTextOf(markdown)
        assertEquals("Hello bold italic under both #focus", rich.text)
        assertEquals(markdown, rich.toMarkdown())
    }

    @Test
    public fun `a selection is switched as a whole`() {
        val rich = richTextOf("Hello **bold** *italic* __under__ **__both__** #focus")
        assertFalse(rich.has(mark = TextMark.UNDERLINE, start = 0, end = 5))
        val on = rich.toggled(mark = TextMark.UNDERLINE, start = 0, end = 5)
        assertTrue(on.has(mark = TextMark.UNDERLINE, start = 0, end = 5))
        assertTrue(on.toMarkdown().startsWith("__Hello__ "))
        val off = on.toggled(mark = TextMark.UNDERLINE, start = 5, end = 0)
        assertFalse(off.has(mark = TextMark.UNDERLINE, start = 0, end = 5))
        assertTrue(off.toMarkdown().startsWith("Hello "))
        assertEquals(rich, off)
    }

    @Test
    public fun `typing takes the marks that are on`() {
        val both = setOf(TextMark.BOLD, TextMark.ITALIC)
        val wow = richTextOf("").typed("Wow", both)
        assertEquals("***Wow***", wow.toMarkdown())
        assertEquals("***Wow*** **ok**", wow.typed("Wow ok", BOLD).toMarkdown())
    }

    @Test
    public fun `autocorrect keeps a bold word bold`() {
        val corrected = richTextOf("a **teh** b").typed("a the b", emptySet())
        assertEquals("a **the** b", corrected.toMarkdown())
    }

    @Test
    public fun `what is typed over plain text with a mark on takes the mark`() {
        // Only what really changed: the `t` both words start with stays as it was.
        assertEquals("a t**he** b", richTextOf("a teh b").typed("a the b", BOLD).toMarkdown())
    }

    @Test
    public fun `a new line has no style and ends the marks`() {
        val rich = richTextOf("**a**")
        assertEquals("**a**\n**b**", rich.typed("a\n", BOLD).typed("a\nb", BOLD).toMarkdown())
        assertTrue(rich.endsWithNewLine("a\n"))
        assertFalse(rich.endsWithNewLine("ab"))
        assertFalse(rich.endsWithNewLine("a"))
    }

    @Test
    public fun `the cursor takes the marks before it, none at the start of a line`() {
        val rich = richTextOf("**a**\n*b*")
        assertEquals(emptySet<TextMark>(), rich.marksBefore(0))
        assertEquals(BOLD, rich.marksBefore(1))
        assertEquals(emptySet<TextMark>(), rich.marksBefore(2))
        assertEquals(setOf(TextMark.ITALIC), rich.marksBefore(99))
    }

    @Test
    public fun `a bullet stays in front of its marks and spaces stay outside them`() {
        assertEquals("  - **item** x", richTextOf("  - **item** x").toMarkdown())
        val spaced = richTextOf("a word b").toggled(mark = TextMark.BOLD, start = 1, end = 7)
        assertEquals("a **word** b", spaced.toMarkdown())
        val onlySpaces = richTextOf("a   b").toggled(mark = TextMark.BOLD, start = 1, end = 4)
        assertEquals("a   b", onlySpaces.toMarkdown())
    }

    @Test
    public fun `line breaks are skipped by the buttons`() {
        val rich = richTextOf("ab\ncd").toggled(mark = TextMark.ITALIC, start = 0, end = 5)
        assertEquals("*ab*\n*cd*", rich.toMarkdown())
        assertTrue(rich.has(mark = TextMark.ITALIC, start = 0, end = 5))
        assertFalse(rich.has(mark = TextMark.ITALIC, start = 2, end = 3))
    }

    @Test
    public fun `a cursor alone changes nothing`() {
        val rich = richTextOf("ab")
        assertEquals(rich, rich.toggled(mark = TextMark.BOLD, start = 1, end = 1))
        assertEquals(rich, rich.typed("ab", BOLD))
    }

    @Test
    public fun `equality looks at the styles too`() {
        assertEquals(richTextOf("**a**"), richTextOf("**a**"))
        assertEquals(richTextOf("**a**").hashCode(), richTextOf("**a**").hashCode())
        assertNotEquals(richTextOf("**a**"), richTextOf("a"))
    }

    @Test
    public fun `bold and italic on the same words come back as they were written`() {
        val typed = richTextOf("").typed("Wow", setOf(TextMark.BOLD, TextMark.ITALIC))
        assertEquals("***Wow***", typed.toMarkdown())
        assertEquals(typed, richTextOf(typed.toMarkdown()))
        // Italic with bold right behind it keeps the bold.
        val behind = richTextOf("*a***b**")
        assertEquals("ab", behind.text)
        assertTrue(behind.has(mark = TextMark.BOLD, start = 1, end = 2))
        assertEquals("*a***b**", behind.toMarkdown())
    }

    @Test
    public fun `every mix of bold, italic and underline side by side comes back`() {
        val words = listOf("one", ".", "é", "two")
        // Eight kinds of writing in each of four places: 8 to the fourth.
        for (n in 0 until MIXES) {
            var rich = richTextOf("")
            words.forEachIndexed { place, word ->
                val typing = TextMark.entries.filterTo(HashSet()) { (n shr (place * 3)) and it.bit != 0 }
                rich = rich.typed(rich.text + word, typing)
            }
            val read = richTextOf(rich.toMarkdown())
            assertEquals(rich, read, rich.toMarkdown())
        }
    }

    @Test
    public fun `random writing with all three marks is read back as it was`() {
        assertSurvives(TextMark.entries)
    }

    /** Stores and reads again after each of many random edits made with [marks]. */
    private fun assertSurvives(marks: List<TextMark>) {
        val random = Random(SEED)
        var rich = richTextOf("")
        repeat(EDITS) { edit ->
            rich = randomEdit(rich, marks, random)
            val read = richTextOf(rich.toMarkdown())
            val where = "edit $edit: ${rich.toMarkdown().replace(oldValue = "\n", newValue = "\\n")}"
            assertEquals(rich.text, read.text, where)
            assertEquals(seenStyles(rich), seenStyles(read), where)
        }
    }

    /** The marks of what can be seen to have them: spaces and a bullet's `- ` are stored without. */
    private fun seenStyles(rich: RichText): List<Set<TextMark>> {
        val prefixes = Regex("(?m)^[\\t ]*[-*] ").findAll(rich.text).map { it.range }.toList()
        return rich.text.indices
            .filter { at -> !rich.text[at].isWhitespace() && prefixes.none { at in it } }
            .map { at -> TextMark.entries.filterTo(HashSet()) { rich.has(it, at) } }
    }

    /** Words, spaces, line breaks and bullets, never a mark's own characters. */
    private fun randomEdit(rich: RichText, marks: List<TextMark>, random: Random): RichText {
        val at = random.nextInt(rich.text.length + 1)
        val end = minOf(a = rich.text.length, b = at + random.nextInt(MAX_SPAN))
        return when (random.nextInt(KINDS_OF_EDIT)) {
            0 -> rich.toggled(marks.random(random), at, end)

            1 -> rich.typed(rich.text.removeRange(startIndex = at, endIndex = end), emptySet())

            else -> {
                val piece = PIECES.random(random)
                val typing = marks.filterTo(HashSet()) { random.nextInt(3) == 0 }
                val grown = rich.typed(
                    rich.text.substring(startIndex = 0, endIndex = at) + piece + rich.text.substring(end),
                    typing,
                )
                if (grown.text.length > MAX_LENGTH) grown.typed(grown.text.takeLast(MAX_SPAN), emptySet()) else grown
            }
        }
    }

    private companion object {
        const val SEED = 24
        const val MIXES = 4096
        const val EDITS = 2_000
        const val MAX_SPAN = 12
        const val MAX_LENGTH = 300
        const val KINDS_OF_EDIT = 5
        val PIECES = listOf("a", "word ", " ", "\n", "- ", "#tag ", "é", "😀", "two words", ".")
    }
}
