package com.habitspen.core.domain.journal

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * The text of an entry is read and written exactly as today's app does, on 800 strings full of
 * marks and 100 writers' sessions whose answers that app gave (`tooling/flutter-answers`).
 */
public class JournalFlutterTest {

    private val answers: JsonObject by lazy {
        val stream = checkNotNull(javaClass.getResourceAsStream("/flutter-answers/journal-text.json"))
        Json.parseToJsonElement(stream.bufferedReader(Charsets.UTF_8).use { it.readText() }).jsonObject
    }

    @Test
    public fun `stored text is read as today's app reads it`() {
        val cases = answers.getValue("read").jsonArray
        assertEquals(CASES, cases.size)
        for (case in cases.map { it.jsonObject }) {
            val markdown = case.text("markdown")
            val rich = richTextOf(markdown)
            val blocks = case.getValue("blocks").jsonArray.map(::block)
            assertEquals(blocks, parseJournalText(markdown), markdown)
            assertEquals(case.text("text"), rich.text, markdown)
            assertEquals(case.text("stored"), rich.toMarkdown(), markdown)
        }
    }

    @Test
    public fun `writing with the buttons and the keyboard stores what today's app stores`() {
        val sessions = answers.getValue("sessions").jsonArray
        assertEquals(SESSIONS, sessions.size)
        sessions.forEachIndexed { number, session ->
            var rich = richTextOf("")
            session.jsonArray.map { it.jsonObject }.forEachIndexed { step, taken ->
                val toggle = taken["toggle"]?.jsonPrimitive?.int
                rich = if (toggle != null) {
                    rich.toggled(
                        mark = marksOf(toggle).single(),
                        start = taken.number("start"),
                        end = taken.number("end"),
                    )
                } else {
                    rich.typed(taken.text("text"), marksOf(taken.number("typing")))
                }
                assertEquals(taken.text("stored"), rich.toMarkdown(), "session $number, step $step")
            }
        }
    }

    private fun block(element: JsonElement): JournalBlock {
        val block = element.jsonObject
        val spans = block.getValue("spans").jsonArray.map { span(it.jsonArray) }
        return if (block.getValue("bullet").jsonPrimitive.boolean) {
            JournalBlock.Bullet(spans)
        } else {
            JournalBlock.Paragraph(spans)
        }
    }

    private fun span(parts: JsonArray): JournalSpan {
        val marks = marksOf(parts[1].jsonPrimitive.int)
        return JournalSpan(
            text = parts[0].jsonPrimitive.content,
            bold = TextMark.BOLD in marks,
            italic = TextMark.ITALIC in marks,
            underline = TextMark.UNDERLINE in marks,
            tag = (parts[2] as JsonPrimitive).contentOrNull,
        )
    }

    /** Flutter's `hpStyleBold`, `hpStyleItalic` and `hpStyleUnderline`. */
    private fun marksOf(bits: Int): Set<TextMark> = TextMark.entries.filterTo(HashSet()) { bits and it.bit != 0 }

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    private fun JsonObject.number(key: String): Int = getValue(key).jsonPrimitive.int

    private companion object {
        const val CASES = 813
        const val SESSIONS = 100
    }
}
