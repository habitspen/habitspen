package com.habitspen.core.designsystem

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TimePillTest {

    @get:Rule
    public val compose: ComposeContentTestRule = createComposeRule()

    /** The small time is 45 dp as drawn, as in today's app, and still takes a touch of 48. */
    @Test
    public fun theSmallTimeIsDrawnLowerThanItIsTouched() {
        compose.setContent {
            HpTheme {
                HpTimeStepper(minutesOfDay = 19 * 60, onChange = {}, is24HourOverride = false, large = false)
            }
        }

        val pill = compose.onNodeWithTag("time-pill", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val touch = compose.onNodeWithContentDescription("7:00 PM.", substring = true).getUnclippedBoundsInRoot()

        assertEquals(45f, (pill.bottom - pill.top).value, 0.5f)
        assertEquals(48f, (touch.bottom - touch.top).value, 0.5f)
    }
}
