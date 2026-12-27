package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeWithVelocity
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val TOUCH_SLOP_DP = 8

/**
 * SH-11. How far down, or how fast, a sheet is pulled before it closes: as today's app, which lets an
 * editor go after 120 dp, any other sheet after half its height, and either after a flick of 700 dp a
 * second. The sheet here is 525 dp tall.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HpSheetPullTest {

    @get:Rule
    public val composeRule = createComposeRule()

    private var dismissed = 0

    @Test
    public fun `an editor closes after 140 dp`() {
        show(isEditor = true)
        pull(dp = 140)
        assertEquals(1, dismissed)
    }

    @Test
    public fun `an editor stays after 100 dp`() {
        show(isEditor = true)
        pull(dp = 100)
        assertEquals(0, dismissed)
    }

    @Test
    public fun `another sheet stays when pulled less than half way`() {
        show(isEditor = false)
        pull(dp = 220)
        assertEquals(0, dismissed)
    }

    @Test
    public fun `another sheet closes when pulled past half way`() {
        show(isEditor = false)
        pull(dp = 290)
        assertEquals(1, dismissed)
    }

    @Test
    public fun `a flick of 600 dp a second is too slow`() {
        show(isEditor = false)
        flick(dpPerSecond = 600)
        assertEquals(0, dismissed)
    }

    @Test
    public fun `a flick of 900 dp a second closes`() {
        show(isEditor = false)
        flick(dpPerSecond = 900)
        assertEquals(1, dismissed)
    }

    private fun show(isEditor: Boolean) {
        composeRule.setContent {
            HpTheme {
                HpSheet(visible = true, onDismiss = { dismissed++ }, isEditor = isEditor) {
                    Box(modifier = Modifier.testTag("body").fillMaxWidth().height(500.dp))
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Pulls [dp] down past the touch slop, slowly, and rests before letting go. */
    private fun pull(dp: Int) {
        composeRule.onNodeWithTag("body").performTouchInput {
            val step = (dp + TOUCH_SLOP_DP).dp.toPx() / 10
            down(Offset(x = center.x, y = 20f))
            repeat(10) { moveBy(Offset(x = 0f, y = step), delayMillis = 100) }
            repeat(5) { moveBy(Offset.Zero, delayMillis = 50) }
            up()
        }
        composeRule.waitForIdle()
    }

    private fun flick(dpPerSecond: Int) {
        composeRule.onNodeWithTag("body").performTouchInput {
            swipeWithVelocity(
                start = Offset(x = center.x, y = 20f),
                end = Offset(x = center.x, y = 20f + 70.dp.toPx()),
                endVelocity = dpPerSecond.dp.toPx(),
                durationMillis = 100,
            )
        }
        composeRule.waitForIdle()
    }
}
