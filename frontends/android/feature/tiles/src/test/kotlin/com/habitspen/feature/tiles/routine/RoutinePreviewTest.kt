package com.habitspen.feature.tiles.routine

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.theme.HpFonts
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.letterSpacing
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The live preview at the top of the Routine editor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class RoutinePreviewTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun `the name and the time are drawn as tight as today's app draws them`() {
        rule.compose.setContent {
            HpTheme {
                RoutinePreview(
                    draft = RoutineDraft(name = "Evening", startMinute = 19 * 60),
                    picked = emptyList(),
                )
            }
        }

        assertEquals(-0.3f, rule.compose.onNodeWithText("Evening", useUnmergedTree = true).letterSpacing())
        assertEquals(
            -0.6f,
            rule.compose.onNodeWithText("7:00", substring = true, useUnmergedTree = true).letterSpacing(),
        )
    }

    @Test
    public fun `PM and the space before it are written in the small text font`() {
        rule.compose.setContent {
            HpTheme {
                RoutinePreview(draft = RoutineDraft(startMinute = 19 * 60), picked = emptyList())
            }
        }

        val time = rule.compose.onNodeWithText("7:00 PM", useUnmergedTree = true)
            .fetchSemanticsNode().config[SemanticsProperties.Text].single()
        val small = time.spanStyles.single()

        assertEquals(" PM", time.text.substring(startIndex = small.start, endIndex = small.end))
        assertEquals(HpFonts.Urbanist, small.item.fontFamily)
    }
}
