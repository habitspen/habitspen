package com.habitspen.core.ui.journal

import androidx.compose.ui.unit.dp
import com.habitspen.core.domain.journal.JournalBlock
import com.habitspen.core.domain.journal.parseJournalText
import org.junit.Assert.assertEquals
import org.junit.Test

/** An entry cut into pieces for a list says what it said whole. */
public class JournalPartsTest {

    private fun textOf(part: JournalPart): String = part.block.spans.joinToString("") { it.text }

    @Test
    public fun `an ordinary entry is not cut`() {
        val body = listOf("Up **early**.", "Ran #calm", "", "- one", "- two", "", "Slept").joinToString("\n")

        assertEquals(parseJournalText(body), journalParts(body).map { it.block })
        assertEquals(listOf(0.dp, 8.dp, 4.dp, 8.dp), journalParts(body).map { it.above })
    }

    @Test
    public fun `a long paragraph is cut between lines and loses nothing`() {
        val body = (1..100).joinToString("\n") { "Line $it with #tag and **bold**" }
        val whole = (parseJournalText(body).single() as JournalBlock.Paragraph).spans.joinToString("") { it.text }

        val parts = journalParts(body)

        assertEquals(5, parts.size)
        assertEquals(whole, parts.joinToString("\n", transform = ::textOf))
        assertEquals(listOf(0.dp, 0.dp, 0.dp, 0.dp, 0.dp), parts.map { it.above })
        assertEquals(100, parts.sumOf { part -> part.block.spans.count { it.tag == "tag" } })
    }

    @Test
    public fun `marks that run over a line break stay on both sides of the cut`() {
        val body = "**" + (1..30).joinToString("\n") { "Line $it" } + "**"
        val parts = journalParts(body)

        assertEquals(2, parts.size)
        assertEquals(parseJournalText(body).single().spans.first().bold, parts.last().block.spans.first().bold)
    }
}
