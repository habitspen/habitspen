package com.habitspen.core.ui.count

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The counting number (`HpAnimatedCountText`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class CountUpTest {

    @get:Rule
    public val compose: ComposeContentTestRule = createComposeRule()

    private fun show(count: Int) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HpTheme {
                val shown by rememberCountUp(count)
                BasicText("$shown items")
            }
        }
    }

    @Test
    public fun `it never says nothing when there is something`() {
        show(count = 40)

        compose.onNodeWithText("1 items").assertExists()
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithText("40 items").assertExists()
    }

    /** Cut off, the last number would only come with the very end of the count. */
    @Test
    public fun `it rounds to the next number as today's app does`() {
        show(count = 3)

        // 80 of the 106 ms this count takes: 2.9 of 3.
        compose.mainClock.advanceTimeBy(80)

        compose.onNodeWithText("3 items").assertExists()
    }

    @Test
    public fun `nothing is said as nothing`() {
        show(count = 0)

        compose.onNodeWithText("0 items").assertExists()
    }
}
