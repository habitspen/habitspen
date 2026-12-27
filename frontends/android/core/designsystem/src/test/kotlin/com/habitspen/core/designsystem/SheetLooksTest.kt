package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ThemeId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A sheet's edge, as today's app draws it: none on Light, on the dark themes along the top and sides. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SheetLooksTest {

    @get:Rule
    public val composeRule = createComposeRule()

    private class Picture(val pixels: PixelMap, val row: Int) {
        /** The sheet's own colour, well inside it. */
        val ground: Color = pixels[INSIDE, row]
        val leftEdge: Color = pixels[0, row]
        val rightEdge: Color = pixels[pixels.width - 1, row]
        val foot: Color = pixels[pixels.width / 2, pixels.height - 1]
    }

    /** The sheet with nothing in it but room, read along a row through the middle of that room. */
    private fun picture(theme: ThemeId): Picture {
        composeRule.setContent {
            HpTheme(theme = theme, motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}) {
                    Box(Modifier.fillMaxWidth().height(200.dp).testTag("body"))
                }
            }
        }
        composeRule.waitForIdle()
        val body = composeRule.onNodeWithTag("body").getUnclippedBoundsInRoot()
        val row = with(composeRule.density) { ((body.top + body.bottom) / 2f).roundToPx() }
        return Picture(composeRule.onRoot().captureToImage().toPixelMap(), row)
    }

    @Test
    public fun `a light sheet has no line round it`() {
        val sheet = picture(ThemeId.LIGHT)

        assertEquals(sheet.ground, sheet.leftEdge)
        assertEquals(sheet.ground, sheet.rightEdge)
    }

    @Test
    public fun `a dark sheet is edged at its sides and not at its foot`() {
        val sheet = picture(ThemeId.DARK)

        assertNotEquals(sheet.ground, sheet.leftEdge)
        assertNotEquals(sheet.ground, sheet.rightEdge)
        assertEquals(sheet.ground, sheet.foot)
    }

    @Test
    @Config(qualifiers = "w900dp-h400dp-land-xhdpi")
    public fun `on a wide screen a sheet is 640 wide and stands in the middle`() {
        picture(ThemeId.LIGHT)

        val body = composeRule.onNodeWithTag("body").getUnclippedBoundsInRoot()
        val screen = composeRule.onRoot().getUnclippedBoundsInRoot()

        assertEquals(640f, (body.right - body.left).value, 0.5f)
        assertEquals((screen.right - body.right).value, body.left.value, 0.5f)
    }

    private companion object {
        const val INSIDE = 20
    }
}
