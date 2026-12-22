package com.habitspen.core.model

import com.habitspen.core.testing.SharedFiles
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies [BUILT_IN_PROMPTS] matches `shared/journal-prompts.json` verbatim (03 §8, exception X4).
 */
public class BuiltInPromptsTest {

    @Test
    public fun `BUILT_IN_PROMPTS matches shared journal-prompts json in exact order`() {
        val array = Json.parseToJsonElement(SharedFiles.readSharedText("journal-prompts.json")).jsonArray
        assertEquals(24, array.size)
        assertEquals(array.size, BUILT_IN_PROMPTS.size)

        array.forEachIndexed { index, element ->
            val obj = element.jsonObject
            val prompt = BUILT_IN_PROMPTS[index]
            assertEquals(obj.getValue("id").jsonPrimitive.content, prompt.id)
            assertEquals(obj.getValue("text").jsonPrimitive.content, prompt.text)
            assertEquals(obj.getValue("category").jsonPrimitive.content, prompt.topic.wire)
        }

        for (topic in PromptTopic.entries) {
            assertEquals(4, BUILT_IN_PROMPTS.count { it.topic == topic })
        }
    }
}
