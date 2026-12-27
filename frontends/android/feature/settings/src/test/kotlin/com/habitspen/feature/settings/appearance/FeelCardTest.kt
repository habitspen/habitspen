package com.habitspen.feature.settings.appearance

import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.Appearance
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.lightColors
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Motion and feel card, drawn as in today's app (ST-03). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class FeelCardTest {

    @get:Rule
    public val rule = createComposeRule()

    private fun show() {
        rule.setContent {
            HpTheme {
                FeelCard(appearance = Appearance(reduceMotion = true), onChoose = {})
            }
        }
    }

    private fun PixelMap.at(x: Dp, y: Dp) = with(rule.density) { get(x = x.roundToPx(), y = y.roundToPx()) }

    @Test
    public fun `the Motion switch is the small one, 40 high inside`() {
        show()

        val reduce = rule.onNodeWithText("Reduce").getUnclippedBoundsInRoot()

        assertEquals(40f, (reduce.bottom - reduce.top).value, 0.5f)
    }

    @Test
    public fun `the chosen half of it is a dark pill`() {
        show()

        val reduce = rule.onNodeWithText("Reduce").getUnclippedBoundsInRoot()
        val pixels = rule.onRoot().captureToImage().toPixelMap()

        assertEquals(lightColors.reverse, pixels.at(x = reduce.left + 8.dp, y = (reduce.top + reduce.bottom) / 2))
    }

    @Test
    public fun `the lines between the rows stop short of the right side too`() {
        show()

        val root = rule.onRoot().getUnclippedBoundsInRoot()
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        // Six short of the card's right side, clear of the switches and of the rounded corners.
        val x = with(rule.density) { (root.right - 6.dp).roundToPx() }
        val top = with(rule.density) { 30.dp.roundToPx() }
        val bottom = with(rule.density) { (root.bottom - 30.dp).roundToPx() }

        assertEquals(1, (top until bottom).map { pixels[x, it] }.distinct().size)
    }
}
