package com.habitspen.core.domain.journal

import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test
import kotlin.test.assertIs

/** J-04: an entry's marks, every case of Flutter's `journal_markdown_test.dart`. */
public class JournalTextTest {

    private fun plain(text: String) = JournalSpan(text, bold = false, italic = false, underline = false, tag = null)

    @Test
    public fun `the shared examples are read as the website and today's app read them`() {
        val file = Json.parseToJsonElement(SharedFiles.readSharedText("journal-format-cases.json")).jsonObject
        val cases = file.getValue("cases").jsonArray.map { it.jsonObject }
        assertEquals(SHARED_CASES, cases.size)
        for (case in cases) {
            val text = case.getValue("text").jsonPrimitive.content
            val expected = case.getValue("spans").jsonArray.map { span ->
                span.jsonArray.map { it.jsonPrimitive.content }
            }
            assertEquals(expected, shown(text), text)
        }
    }

    /** What is shown and its marks as `b`, `i` and `u`; neighbours with the same marks are one stretch. */
    private fun shown(text: String): List<List<String>> {
        val out = ArrayList<List<String>>()
        val spans = assertIs<JournalBlock.Paragraph>(parseJournalText(text).single()).spans
        for (span in spans) {
            val marks = (if (span.bold) "b" else "") + (if (span.italic) "i" else "") +
                (if (span.underline) "u" else "")
            val last = out.lastOrNull()
            if (last != null && last[1] == marks) {
                out[out.lastIndex] = listOf(last[0] + span.text, marks)
            } else {
                out.add(listOf(span.text, marks))
            }
        }
        return out
    }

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
        val all = spans.first { it.text == "all" }
        assertEquals(
            Triple(first = true, second = true, third = true),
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

    private companion object {
        const val SHARED_CASES = 29
    }
}
