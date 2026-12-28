package com.habitspen.feature.settings.appearance

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.Appearance
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.hasGlassTopLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Appearance page: every choice is told at once (ST-03). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AppearanceTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val chosen = mutableListOf<DeviceSetting>()

    private fun show(appearance: Appearance = Appearance(), width: Dp = Dp.Unspecified) {
        rule.compose.setContent {
            HpTheme {
                Box(modifier = Modifier.width(width)) {
                    AppearanceContent(
                        state = AppearanceUiState(appearance = appearance),
                        onEvent = { if (it is AppearanceEvent.Choose) chosen += it.setting },
                        onBack = {},
                    )
                }
            }
        }
    }

    @Test
    public fun `on Liquid Glass a theme card has the light line along its top`() {
        rule.compose.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                Box(modifier = Modifier.background(HpColors.GlassBase)) {
                    AppearanceContent(state = AppearanceUiState(appearance = Appearance()), onEvent = {}, onBack = {})
                }
            }
        }

        val card = rule.compose.onNodeWithContentDescription("Black: True black for OLED").performScrollTo()

        assertTrue(card.hasGlassTopLine())
        // Over the coloured edge of the picked one too.
        assertTrue(rule.compose.onNodeWithContentDescription("Light: Grey mist").performScrollTo().hasGlassTopLine())
    }

    @Test
    public fun `a theme card says its name and its line, and picks it`() {
        show()

        rule.compose.onNodeWithContentDescription("Black: True black for OLED").performScrollTo().performClick()

        assertEquals(listOf<DeviceSetting>(DeviceSetting.Theme(ThemeId.BLACK)), chosen)
    }

    @Test
    public fun `another accent is taken, the one already on is not written again`() {
        show()

        rule.compose.onNodeWithContentDescription("Orange accent colour").performScrollTo().performClick()
        rule.compose.onNodeWithContentDescription("Blue accent colour").performClick()

        assertEquals(listOf<DeviceSetting>(DeviceSetting.Accent(AccentId.BLUE)), chosen)
    }

    @Test
    public fun `the three of motion and feel`() {
        show(Appearance(haptics = false))

        rule.compose.onNodeWithContentDescription("Celebrate perfect days").performScrollTo().performClick()
        rule.compose.onNodeWithText("Reduce").performScrollTo().performClick()
        rule.compose.onNodeWithContentDescription("Vibrate on ticks").performScrollTo().performClick()

        val expected = listOf<DeviceSetting>(
            DeviceSetting.Celebrations(false),
            DeviceSetting.ReduceMotion(true),
            DeviceSetting.Haptics(true),
        )
        assertEquals(expected, chosen)
    }

    @Test
    @Config(fontScale = 2f)
    public fun `large text keeps two theme cards in a row, as today's app does`() {
        show()

        val light = rule.compose.onNodeWithContentDescription("Light: Grey mist").fetchSemanticsNode()
        val dark = rule.compose.onNodeWithContentDescription("Dark: Graphite").fetchSemanticsNode()

        assertEquals(light.positionInRoot.y, dark.positionInRoot.y, 1f)
    }

    @Test
    public fun `a long accent name stays on one line on a narrow screen`() {
        show(width = 260.dp)

        val blue = rule.compose.onNodeWithContentDescription("Blue accent colour").fetchSemanticsNode()
        val magenta = rule.compose.onNodeWithContentDescription("Magenta accent colour").fetchSemanticsNode()

        assertEquals(blue.size.height, magenta.size.height)
    }

    @Test
    @Config(fontScale = 2f)
    public fun `the two rows of accents stand 6 apart, as in today's app`() {
        show()

        val orange = rule.compose.onNodeWithContentDescription("Orange accent colour").fetchSemanticsNode()
        val green = rule.compose.onNodeWithContentDescription("Green accent colour").fetchSemanticsNode()
        val gap = green.positionInRoot.y - orange.positionInRoot.y - orange.size.height

        // Two pixels to a dp on this screen.
        assertEquals(12f, gap, 1f)
    }
}
