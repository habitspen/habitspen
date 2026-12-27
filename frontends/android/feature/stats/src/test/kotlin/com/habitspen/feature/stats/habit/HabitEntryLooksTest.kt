package com.habitspen.feature.stats.habit

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.em
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.stats.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A linked entry on a habit page is set as today's app sets it (`habit_detail_screen.dart`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h4000dp-xhdpi")
public class HabitEntryLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun styleOf(words: String): TextStyle {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(words, substring = true, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style
    }

    private val actions = HabitPageActions(edit = {}, write = {}, editEntry = {}, openDay = {}, say = {})
    private val back = HabitBack(label = R.string.stats_back_tiles, spoken = R.string.stats_back_to_tiles, go = {})

    private fun show() {
        val page = samplePage()
        val written = page.copy(entries = page.entries.map { it.copy(sourceLabel = "Claude") })
        compose.setContent {
            HpTheme {
                HabitPageContent(state = written, onEvent = {}, actions = actions, back = back)
            }
        }
        compose.waitForIdle()
    }

    @Test
    public fun `its text has lines as roomy and what wrote it stands upright`() {
        show()

        assertEquals(1.5.em, styleOf("chapters.").lineHeight)
        assertNotEquals(FontStyle.Italic, styleOf("Added via").fontStyle)
    }
}
