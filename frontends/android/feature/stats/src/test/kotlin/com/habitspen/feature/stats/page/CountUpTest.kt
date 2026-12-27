package com.habitspen.feature.stats.page

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextStyle
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The counting numbers of the Stats tab and the Habit page. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class CountUpTest {

    @get:Rule
    public val compose: ComposeContentTestRule = createComposeRule()

    /** Cut off, the last number would only come with the very end of the count, after a visible wait. */
    @Test
    public fun `it rounds to the next number as today's app does`() {
        compose.mainClock.autoAdvance = false
        compose.setContent { HpTheme { CountUp(value = 3, style = TextStyle.Default, durationMs = 700) } }

        compose.mainClock.advanceTimeBy(560)

        compose.onNodeWithText("3").assertExists()
    }
}
