package com.habitspen.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpIconPicker
import com.habitspen.core.designsystem.icons.data.habitIconSets
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.PaletteColor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PIXELS_PER_DP = 2f

/** How the colour and icon pickers show what is picked, as today's app does. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class PickerLooksTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public fun `the picked colour has a ring standing off its disc`() {
        composeRule.setContent {
            HpTheme {
                Box(Modifier.background(Color.White).width(360.dp)) {
                    HpColorSwatches(selected = PaletteColor.BLUE, onSelect = {})
                }
            }
        }
        val tone = HabitColors.forPalette(palette = PaletteColor.BLUE, isDark = false).color

        val picture = composeRule.onNodeWithContentDescription("Blue").captureToImage().toPixelMap()

        // The swatch is 44 across: a ring of 2.5, a gap of 2.5, then the disc.
        fun fromItsEdge(dp: Float) = picture[
            (picture.width / 2 - (22f - dp) * PIXELS_PER_DP).toInt(),
            picture.height / 2,
        ]

        assertEquals("ring", tone, fromItsEdge(1.25f))
        assertEquals("gap", Color.White, fromItsEdge(3.75f))
        assertEquals("disc", tone, fromItsEdge(7f))
    }

    @Test
    public fun `the open icon group stands mid-row, when shown and when tapped`() {
        val middle = habitIconSets.size / 2
        val opened = habitIconSets[middle]
        composeRule.setContent {
            HpTheme { HpIconPicker(selected = opened.entries.first().key, onSelect = {}, title = "Icon") }
        }
        assertMidRow("${opened.name} icons")

        val next = "${habitIconSets[middle + 1].name} icons"
        composeRule.onNodeWithContentDescription(next).performClick()
        composeRule.waitForIdle()
        assertMidRow(next)
    }

    private fun assertMidRow(description: String) {
        val chip = composeRule.onNodeWithContentDescription(description).getUnclippedBoundsInRoot()
        assertEquals(description, 180f, ((chip.left + chip.right) / 2).value, 1f)
    }
}
