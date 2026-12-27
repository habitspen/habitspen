package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
import com.habitspen.core.designsystem.controls.HpConfirmCard
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * A question over a sheet, as today's app asks it (`HpConfirmOverlay`): the sheet alone turns pale
 * behind the card, the rest of the screen stays as it was, and both answers are written bold at 16.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class DialogLooksTest {

    @get:Rule
    public val composeRule = createComposeRule()

    private fun askOverASheet() {
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}) {
                    HpTallSheet(share = 0.5f) { Box(Modifier.fillMaxSize().testTag("body")) }
                    HpConfirmCard(
                        title = "Delete it?",
                        body = "This can't be undone.",
                        confirmLabel = "Delete",
                        cancelLabel = "Keep it",
                        onConfirm = {},
                        onCancel = {},
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    public fun `the veil begins under the grab handle, where the sheet's own content does`() {
        askOverASheet()

        val sheet = composeRule.onNodeWithTag("body").getUnclippedBoundsInRoot()
        val veil = composeRule.onNodeWithTag("confirm-veil", useUnmergedTree = true).getUnclippedBoundsInRoot()

        assertEquals(sheet.top.value, veil.top.value, 0.6f)
    }

    @Test
    public fun `Android adds no shade of its own around the card`() {
        askOverASheet()

        assertEquals(0f, checkNotNull(ShadowDialog.getLatestDialog().window).attributes.dimAmount, 0.001f)
    }

    @Test
    public fun `the system's buttons stay dark on a light theme`() {
        askOverASheet()

        val window = checkNotNull(ShadowDialog.getLatestDialog().window)
        val bars = WindowCompat.getInsetsController(window, window.decorView)

        assertTrue(bars.isAppearanceLightNavigationBars)
        assertTrue(bars.isAppearanceLightStatusBars)
    }

    @Test
    public fun `both answers are bold at 16`() {
        askOverASheet()

        for (answer in listOf("Delete", "Keep it")) {
            val layouts = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(answer, useUnmergedTree = true)
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val style = layouts.single().layoutInput.style

            assertEquals(answer, 16f, style.fontSize.value)
            assertEquals(answer, FontWeight.Bold, style.fontWeight)
        }
    }
}
