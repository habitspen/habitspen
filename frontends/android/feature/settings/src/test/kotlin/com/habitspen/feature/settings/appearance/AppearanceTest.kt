package com.habitspen.feature.settings.appearance

import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.habitspen.core.data.Appearance
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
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

    private fun show(appearance: Appearance = Appearance()) {
        rule.compose.setContent {
            HpTheme {
                AppearanceContent(
                    state = AppearanceUiState(appearance = appearance),
                    onEvent = { if (it is AppearanceEvent.Choose) chosen += it.setting },
                    onBack = {},
                )
            }
        }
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
}
