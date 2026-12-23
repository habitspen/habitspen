package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.designsystem.theme.HpGlassBackdropCache
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * SH-06. Verifies Liquid Glass's 3-glow backdrop is rendered into an offscreen bitmap once, reused
 * across recompositions, re-rendered when the accent changes, and dropped when leaving Glass
 * (stage-b.md §3, §9 B1).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class GlassBackdropTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Before
    public fun resetCacheBefore() {
        HpGlassBackdropCache.resetForTest()
    }

    @After
    public fun resetCacheAfter() {
        HpGlassBackdropCache.resetForTest()
    }

    @Test
    public fun glassBackdropDrawsOnceReusesAcrossRecompositionsAndDropsOnLeaving() {
        var theme by mutableStateOf(ThemeId.GLASS)
        var accent by mutableStateOf(AccentId.ORANGE)
        var tick by mutableIntStateOf(0)

        composeRule.setContent {
            HpTheme(
                theme = theme,
                accent = accent,
                motion = HpMotion(MotionLevel.NONE),
                haptics = HpHaptics(enabled = false) {},
            ) {
                Box(modifier = Modifier.size(width = 360.dp, height = 640.dp)) {
                    HpBackdropFill()
                    // Read tick so we can force a parent recomposition without changing size/accent.
                    if (tick >= 0) {
                        Box(modifier = Modifier.size(1.dp))
                    }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onRoot().captureToImage()
        assertTrue(HpGlassBackdropCache.hasCachedBitmap)
        assertEquals(1, HpGlassBackdropCache.renderCount)

        tick++
        composeRule.waitForIdle()
        composeRule.onRoot().captureToImage()
        assertEquals(1, HpGlassBackdropCache.renderCount)

        accent = AccentId.BLUE
        composeRule.waitForIdle()
        composeRule.onRoot().captureToImage()
        assertEquals(2, HpGlassBackdropCache.renderCount)

        theme = ThemeId.LIGHT
        composeRule.waitForIdle()
        assertFalse(HpGlassBackdropCache.hasCachedBitmap)
    }
}
