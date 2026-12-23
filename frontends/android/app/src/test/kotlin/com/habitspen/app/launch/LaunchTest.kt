package com.habitspen.app.launch

import android.content.Context
import android.util.TypedValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.habitspen.app.R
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
import androidx.core.splashscreen.R as SplashR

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
    public fun logoStartsWhereAndroidsSplashDrewItAndSettlesAbove() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) { HpLaunchIntro(onDone = {}) }
        }
        composeRule.mainClock.advanceTimeByFrame()
        val start = boundsOf(LAUNCH_MARK_TAG)
        val screenHeight = composeRule.onRoot().fetchSemanticsNode().size.height
        assertEquals("centred on the screen", screenHeight / 2f, start.center.y, 1f)
        assertEquals("the splash picture's size", 183.5f, start.width / density(), 1f)

        // 52% of 780 ms after the 260 ms hold: the logo has settled and the card is still solid.
        composeRule.mainClock.advanceTimeBy(260L + 410L)
        val settled = boundsOf(LAUNCH_MARK_TAG)
        assertEquals("112 dp wide", 112f, settled.width / density(), 2f)
        assertEquals("lifted 30 dp", 30f, (start.center.y - settled.center.y) / density(), 1f)
        val word = boundsOf(LAUNCH_WORDMARK_TAG)
        assertTrue("the name stands under the logo", word.top > settled.bottom)
    }

    @Test
    public fun androidsSplashShowsTheBareLogoTheIntroStartsFrom() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val theme = context.resources.newTheme().apply { applyStyle(R.style.Theme_HabitsPen_Starting, true) }
        val icon = TypedValue()
        assertTrue(theme.resolveAttribute(SplashR.attr.windowSplashScreenAnimatedIcon, icon, false))
        assertEquals("not the launcher icon with its grey tile", R.drawable.ic_launcher_foreground, icon.data)
    }

    private fun density(): Float = composeRule.density.density

    private fun boundsOf(tag: String): Rect = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    public fun fadesMotionHolds260MsThenFadesIn200Ms() {
        var done = false
        var reveal = 0f
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FADES)) {
                HpLaunchIntro(onDone = { done = true }, onRevealProgress = { reveal = it })
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals("the app underneath never grows under Reduce motion", 1f, reveal, 0f)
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
