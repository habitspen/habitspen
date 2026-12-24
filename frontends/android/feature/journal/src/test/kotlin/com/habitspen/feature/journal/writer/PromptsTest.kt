package com.habitspen.feature.journal.writer

import com.habitspen.core.model.BUILT_IN_PROMPTS
import com.habitspen.feature.journal.journaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The prompts (J-06). */
class PromptsTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    /** J-06. */
    @Test
    fun `prompts of one's own are added, listed first and deleted`() = runTest {
        journaling(this) {
            val model = writer()
            assertEquals(expected = BUILT_IN_PROMPTS.size, actual = model.shown.prompts.size)

            send(model, WriterEvent.OpenPrompts, WriterEvent.AddPrompt("  "), WriterEvent.AddPrompt("Mine?"))

            val sheet = assertNotNull(model.shown.promptsSheet)
            assertEquals(expected = listOf("Mine?"), actual = sheet.own.map { it.text })
            assertEquals(expected = 1, actual = sheet.added)
            assertTrue("Mine?" in model.shown.prompts)

            send(model, WriterEvent.DeletePrompt(sheet.own.single().id), WriterEvent.ClosePrompts)

            assertNull(model.shown.promptsSheet)
            assertEquals(expected = BUILT_IN_PROMPTS.size, actual = model.shown.prompts.size)
        }
    }

    /** J-06. */
    @Test
    fun `shuffle moves the list on by one`() = runTest {
        journaling(this) {
            val model = writer()
            val before = model.shown.prompts

            send(model, WriterEvent.Shuffle)

            assertEquals(expected = before.drop(1) + before.first(), actual = model.shown.prompts)
        }
    }
}
