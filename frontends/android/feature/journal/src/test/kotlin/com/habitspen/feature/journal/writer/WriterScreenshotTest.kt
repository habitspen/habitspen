package com.habitspen.feature.journal.writer

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The writer in the four themes and at 2× text, its panels and sheets in Light (J-05, J-06). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class WriterScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private fun light(name: String, state: WriterUiState, fontScale: Float = 1f) {
        rule.capture(name = name, fontScale = fontScale) { WriterContent(state = state, onEvent = {}) }
    }

    @Test
    public fun filled() {
        rule.captureMatrix(baseName = "c5_writer") { WriterContent(state = fullEntry, onEvent = {}) }
    }

    @Test
    public fun empty() {
        light("c5_writer_new", newEntry)
    }

    @Test
    public fun more() {
        light("c5_writer_more", fullEntry.copy(panel = WriterPanel.MORE))
    }

    @Test
    public fun mood() {
        light("c5_writer_mood", fullEntry.copy(panel = WriterPanel.MOOD))
    }

    @Test
    public fun link() {
        light("c5_writer_link", fullEntry.copy(panel = WriterPanel.LINK))
    }

    @Test
    public fun journals() {
        light("c5_writer_journal", newEntry.copy(panel = WriterPanel.JOURNAL))
    }

    @Test
    public fun date() {
        light("c5_writer_date", newEntry.copy(panel = WriterPanel.DATE))
    }

    @Test
    public fun prompts() {
        light("c5_writer_prompt", fullEntry.copy(panel = WriterPanel.PROMPT))
    }

    @Test
    public fun myPrompts() {
        val sheet = ownPrompts.copy(problem = LimitRefusal.Prompts)
        light("c5_writer_my_prompts", newEntry.copy(promptsSheet = sheet))
    }

    @Test
    public fun discard() {
        light("c5_writer_discard", fullEntry.copy(asksToDiscard = true))
    }

    @Test
    public fun largeTextWithPanel() {
        light("c5_writer_panel_large", fullEntry.copy(panel = WriterPanel.MORE), fontScale = 2f)
    }
}
