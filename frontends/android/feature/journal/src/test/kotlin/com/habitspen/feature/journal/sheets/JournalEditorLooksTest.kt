package com.habitspen.feature.journal.sheets

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.PaletteColor
import com.habitspen.feature.journal.tab.JournalEditorState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The new journal's sheet stands as today's app lays it out (`journal_editor_sheet.dart`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalEditorLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun show() {
        val editor = JournalEditorState(id = null, name = "", color = PaletteColor.ORANGE)
        compose.setContent { HpTheme { JournalEditorContent(editor = editor, onEvent = {}) } }
    }

    @Test
    public fun `everything in it stands 18 in, as far as its header`() {
        show()

        val name = compose.onNodeWithText("Name").getUnclippedBoundsInRoot()
        val cancel = compose.onNodeWithText("Cancel", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(18f, name.left.value, 0.6f)
        // The header has its own 8 and 12 inside those 18.
        assertEquals(38f, cancel.left.value, 0.6f)
    }

    @Test
    public fun `the colour picked is named and the journal's name is written large`() {
        show()

        compose.onNodeWithText("Orange").assertExists()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Journal name", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(22.sp, layouts.single().layoutInput.style.fontSize)
    }
}
