package com.habitspen.core.domain.journal

import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertIs

/** J-04: an entry's marks, every case of Flutter's `journal_markdown_test.dart`. */
public class JournalTextTest {

    private fun plain(text: String) = JournalSpan(text, bold = false, italic = false, underline = false, tag = null)

    @Test
    public fun `bold, italic, bullets and tags`() {
        val blocks = parseJournalText(
            "Hello **world** and *friend* #Focus\n- First **item** #morning_run\n* Second *item*",
        )
        assertEquals(3, blocks.size)
        val paragraph = assertIs<JournalBlock.Paragraph>(blocks[0]).spans
        assertEquals(listOf("Hello ", "world", " and ", "friend", " ", "#Focus"), paragraph.map { it.text })
        assertEquals(listOf(false, true, false, false, false, false), paragraph.map { it.bold })
        assertEquals(listOf(false, false, false, true, false, false), paragraph.map { it.italic })
        assertEquals("focus", paragraph.last().tag)
        val first = assertIs<JournalBlock.Bullet>(blocks[1]).spans
        assertEquals("morning_run", first.last().tag)
        assertIs<JournalBlock.Bullet>(blocks[2])
    }

    @Test
    public fun `unclosed marks and code stay as typed`() {
        val text = "Unclosed **bold and *italic <script>alert(1)</script> javascript:void(0)"
        val blocks = parseJournalText(text)
        val spans = assertIs<JournalBlock.Paragraph>(blocks.single()).spans
        assertEquals(text, spans.joinToString("") { it.text })
        assertEquals(emptyList<JournalSpan>(), spans.filter { it.bold || it.italic || it.underline })
    }

    @Test
    public fun `underline, and marks inside each other`() {
        val spans = assertIs<JournalBlock.Paragraph>(
            parseJournalText("Plain __under__ and **__bold-under__** and ***__all__*** #tag").single(),
        ).spans
        assertEquals(
            listOf("under"),
            spans.filter { it.underline && !it.bold }.map { it.text },
        )
        val both = spans.first { it.text == "bold-under" }
        assertEquals(true to true, both.bold to both.underline)
        // Three asterisks on both sides are read as bold with one asterisk left over on each side,
        // as today's app reads them (a fault of its own, told to the owner).
        val all = spans.first { it.text == "all" }
        assertEquals(
            Triple(first = true, second = false, third = true),
            Triple(first = all.bold, second = all.italic, third = all.underline),
        )
        assertEquals("tag", spans.last().tag)
    }

    @Test
    public fun `a tag keeps the style around it`() {
        val spans = assertIs<JournalBlock.Paragraph>(parseJournalText("**run #Fast**").single()).spans
        assertEquals("fast", spans.last().tag)
        assertEquals(true, spans.last().bold)
    }

    @Test
    public fun `marks around nothing but spaces stay visible`() {
        val spans = assertIs<JournalBlock.Paragraph>(parseJournalText("a ** ** b __ __ c * * d").single()).spans
        assertEquals("a ** ** b __ __ c * * d", spans.joinToString("") { it.text })
    }

    @Test
    public fun `a blank line makes a new paragraph, and a bullet ends one`() {
        // The first two breaks as Windows writes them, the rest as the phone does.
        val cr = "\r"
        val blocks = parseJournalText(
            """
            one$cr
            two$cr
            $cr
              three
              - four
            five
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                JournalBlock.Paragraph(listOf(plain("one\ntwo"))),
                JournalBlock.Paragraph(listOf(plain("  three"))),
                JournalBlock.Bullet(listOf(plain("four"))),
                JournalBlock.Paragraph(listOf(plain("five"))),
            ),
            blocks,
        )
    }

    @Test
    public fun `nothing gives no blocks`() {
        assertEquals(emptyList<JournalBlock>(), parseJournalText(""))
        assertEquals(emptyList<JournalBlock>(), parseJournalText("\n  \n"))
    }

    @Test
    public fun `italic steps over a bold pair inside it`() {
        val spans = assertIs<JournalBlock.Paragraph>(parseJournalText("*a **b** c*").single()).spans
        assertEquals(listOf("a ", "b", " c"), spans.map { it.text })
        assertEquals(listOf(true, true, true), spans.map { it.italic })
        assertEquals(listOf(false, true, false), spans.map { it.bold })
    }
}
