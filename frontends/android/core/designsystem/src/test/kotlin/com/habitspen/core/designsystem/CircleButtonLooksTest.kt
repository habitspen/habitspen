package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today's app draws a round button's icon at 22 when the button is 44 across, and at 20 below. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class CircleButtonLooksTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun `a round button's icon is as large as in today's app`() {
        composeRule.setContent {
            HpTheme {
                Column {
                    Round(diameter = 44.dp, tag = "large")
                    Icon(size = 22.dp, tag = "at 22")
                    Round(diameter = 40.dp, tag = "small")
                    Icon(size = 20.dp, tag = "at 20")
                }
            }
        }

        assertEquals(redWidth("at 22"), redWidth("large"))
        assertEquals(redWidth("at 20"), redWidth("small"))
    }

    @Composable
    private fun Round(diameter: Dp, tag: String) {
        HpCircleButton(
            icon = HpHabitIcons.TRASH,
            contentDescription = tag,
            onClick = {},
            modifier = Modifier.testTag(tag),
            diameter = diameter,
            tint = Color.Red,
        )
    }

    @Composable
    private fun Icon(size: Dp, tag: String) {
        Box(Modifier.testTag(tag)) { HpIcon(icon = HpHabitIcons.TRASH, size = size, tint = Color.Red) }
    }

    /** From the first to the last column of pixels the icon's red reaches. */
    private fun redWidth(tag: String): Int {
        val picture = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        val red = (0 until picture.width).filter { x ->
            (0 until picture.height).any { y -> picture[x, y].let { it.red > 0.6f && it.green < 0.4f } }
        }
        return red.last() - red.first() + 1
    }
}
