package com.habitspen.feature.journal.writer

import android.view.View
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The writer in its sheet, over Android's three buttons, which are 48 dp here. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class WriterInSheetTest {

    @get:Rule
    public val compose = createComposeRule()

    private fun show(state: WriterUiState) {
        var view: View? = null
        compose.setContent {
            view = LocalView.current
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                HpSheet(visible = true, onDismiss = {}, showHandle = false) {
                    WriterContent(state = state, onEvent = {})
                }
            }
        }
        compose.runOnIdle {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 96))
                .build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(view), insets)
        }
        compose.waitForIdle()
    }

    @Test
    public fun `the writer takes its share of the whole screen, as in today's app`() {
        show(newEntry)

        // The header's Cancel stands where it does in a writer of 614.4 dp that ends at the screen's edge.
        val cancel = compose.onNodeWithText("Cancel").getUnclippedBoundsInRoot()
        val add = compose.onNodeWithTag(SAVE_PILL, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(640f - 0.96f * 640f, minOf(a = cancel.top, b = add.top).value - HEADER_ABOVE, 0.6f)
    }

    @Test
    public fun `My prompts reaches the screen's edge, as in today's app`() {
        show(newEntry.copy(promptsSheet = ownPrompts))

        val prompts = compose.onNodeWithTag(PROMPTS_LAYER).getUnclippedBoundsInRoot()

        assertEquals(640f, prompts.bottom.value, 0.6f)
    }

    @Test
    public fun `a prompt of one's own stands in as high a row as in today's app`() {
        show(newEntry.copy(promptsSheet = ownPrompts))

        val bins = compose.onAllNodesWithContentDescription("Delete prompt")
        val first = bins[0].getUnclippedBoundsInRoot()
        val second = bins[1].getUnclippedBoundsInRoot()

        // A bin of 48, 10 above and below it, the border of 1, and 8 to the next row.
        assertEquals(48f + 20f + 2f + 8f, (second.top - first.top).value, 0.6f)
    }

    @Test
    public fun `the words of a new prompt start as far into their box as in today's app`() {
        show(newEntry.copy(promptsSheet = ownPrompts))

        val hint = compose.onNodeWithText("Add a custom reflection prompt", substring = true, useUnmergedTree = true)

        // The sheet's 18, then 14 and the 4 that Flutter adds inside an outlined field.
        assertEquals(36f, hint.getUnclippedBoundsInRoot().left.value, 0.6f)
    }

    private companion object {
        /** From the sheet's top to the higher of Cancel and Add. */
        const val HEADER_ABOVE = 10f
    }
}
