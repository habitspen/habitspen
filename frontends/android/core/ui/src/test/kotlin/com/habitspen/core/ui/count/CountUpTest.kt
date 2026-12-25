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

    @Test
    public fun `nothing is said as nothing`() {
        show(count = 0)

        compose.onNodeWithText("0 items").assertExists()
    }
}
