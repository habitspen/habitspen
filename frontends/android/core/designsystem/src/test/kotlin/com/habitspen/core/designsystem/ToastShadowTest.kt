package com.habitspen.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/** SH-11. A toast stands off the page with a shadow, as today's app's does (a `SnackBar` raised by 10). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ToastShadowTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun `the page under a toast is shaded`() {
        val state = HpToastState()
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    HpToastHost(state = state, hasBottomBar = true)
                }
            }
        }
        state.show(text = "Saved")
        composeRule.waitForIdle()

        val card = composeRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .fetchSemanticsNode()
            .boundsInRoot
        val picture = composeRule.onRoot().captureToImage().toPixelMap()
        val under = picture[card.center.x.roundToInt(), card.bottom.roundToInt() + 6]

        // Today's app is a quarter black at its darkest here.
        assertTrue("the page under the toast is $under", under.red < 0.85f)
    }

    @Test
    public fun `the action's pill is 36 high inside its 48 of touch`() {
        val state = HpToastState()
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) { HpToastHost(state = state, hasBottomBar = true) }
        }
        state.show(text = "Archived", actionLabel = "Undo", onAction = {})
        composeRule.waitForIdle()

        val touch = composeRule.onNodeWithText("Undo").fetchSemanticsNode().size.height
        val picture = composeRule.onRoot().captureToImage().toPixelMap()
        val pill = composeRule.onNodeWithText("Undo").fetchSemanticsNode().boundsInRoot
        // The rows that hold the pill's grey, neither the card's black nor the word's orange.
        val rows = (pill.top.roundToInt() until pill.bottom.roundToInt()).filter { y ->
            (pill.left.roundToInt() until pill.right.roundToInt()).any { x -> picture[x, y].red in PILL_GREY }
        }
        val grey = rows.last() - rows.first() + 1

        assertEquals(48f, touch / 2f, 0.5f)
        assertEquals(36f, grey / 2f, 2f)
    }
}

private val PILL_GREY = 0.1f..0.25f
