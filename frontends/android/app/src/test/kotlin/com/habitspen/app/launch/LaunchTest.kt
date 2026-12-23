package com.habitspen.app.launch

import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SH-01. Verifies cold-start launch intro timings for Full (260 + 780 ms), Fades (260 + 200 ms),
 * and None (0 ms) (`stage-b.md §7 & §9`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class LaunchTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun fullMotionHolds260MsThenSettlesOver780Ms() {
        var done = false
        var lastReveal = 0f
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                HpLaunchIntro(
                    onRevealProgress = { lastReveal = it },
                    onDone = { done = true },
                )
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(1_040L, launchIntroTotalMillis(HpMotion(MotionLevel.FULL)))

        // Still holding at 200 ms.
        composeRule.mainClock.advanceTimeBy(200L)
        assertFalse(done)
        assertEquals(0f, lastReveal, 0.01f)

        // Still settling at 700 ms.
        composeRule.mainClock.advanceTimeBy(500L)
        assertFalse(done)

        // Complete after 260 + 780 ms.
        composeRule.mainClock.advanceTimeBy(450L)
        assertTrue(done)
        assertEquals(1f, lastReveal, 0.01f)
    }

    @Test
    public fun fadesMotionHolds260MsThenFadesIn200Ms() {
        var done = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FADES)) {
                HpLaunchIntro(onDone = { done = true })
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(460L, launchIntroTotalMillis(HpMotion(MotionLevel.FADES)))

        composeRule.mainClock.advanceTimeBy(300L)
        assertFalse(done)

        composeRule.mainClock.advanceTimeBy(250L)
        assertTrue(done)
    }

    @Test
    public fun noneMotionFinishesImmediately() {
        var done = false
        var lastReveal = 0f
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpLaunchIntro(
                    onRevealProgress = { lastReveal = it },
                    onDone = { done = true },
                )
            }
        }
        composeRule.waitForIdle()
        assertEquals(0L, launchIntroTotalMillis(HpMotion(MotionLevel.NONE)))
        assertTrue(done)
        assertEquals(1f, lastReveal, 0.01f)
    }
}
