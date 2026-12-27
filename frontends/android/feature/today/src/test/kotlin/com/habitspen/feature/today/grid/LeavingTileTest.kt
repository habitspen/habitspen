package com.habitspen.feature.today.grid

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.today.DAY
import com.habitspen.feature.today.TodayNavigation
import com.habitspen.feature.today.TodayScreen
import com.habitspen.feature.today.TodayTiles
import com.habitspen.feature.today.TodayUiState
import com.habitspen.feature.today.emptyToday
import com.habitspen.feature.today.tileOf
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// From the icon's middle to the left part of the tick circle, clear of its check mark.
private val CIRCLE_RIGHT = 68.dp
private val CIRCLE_DOWN = 58.dp

// The done circle is blue with little red in it; an empty one on the card is nearly white.
private const val MOSTLY_BLUE_RED = 0.5f

// The fade has begun and the fading copy is still strong.
private const val FIRST_FRAMES = 3

/** A ticked Tile fades out over the ones that take its place, as in today's app. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class LeavingTileTest {

    @get:Rule
    public val rule = createComposeRule()

    private var state by mutableStateOf(dayWith(first = null))

    private fun dayWith(first: Int?): TodayUiState = emptyToday(DAY).copy(
        grid = TodayTiles(tiles = listOf(tileOf("Read", value = first), tileOf("Walk"), tileOf("Water"))),
    )

    /** The colour at [spot] of the grid as it is drawn now. */
    private fun colourAt(spot: DpOffset): Color {
        val pixels = rule.onRoot().captureToImage().toPixelMap()
        return with(rule.density) { pixels[spot.x.roundToPx(), spot.y.roundToPx()] }
    }

    @Test
    public fun `the fading copy lies on top of the Tile that takes its place`() {
        rule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FADES), haptics = HpHaptics(enabled = false) {}) {
                TodayScreen(
                    state = state,
                    onEvent = {},
                    navigation = TodayNavigation({}, {}, {}, {}),
                    navigationInset = 0.dp,
                )
            }
        }
        rule.waitForIdle()
        // A point inside the first place's tick circle: empty card there, filled on a done Tile.
        val icon = rule.onNodeWithContentDescription("Open Read").getUnclippedBoundsInRoot()
        val spot = DpOffset(
            x = (icon.left + icon.right) / 2 + CIRCLE_RIGHT,
            y = (icon.top + icon.bottom) / 2 + CIRCLE_DOWN,
        )

        rule.mainClock.autoAdvance = false
        state = dayWith(first = 100)
        // Tells the screen of the tick; the clock stands still.
        rule.waitForIdle()
        repeat(FIRST_FRAMES) { rule.mainClock.advanceTimeByFrame() }

        // The Tile now there is not done: only the done one over it can fill the place blue.
        val red = colourAt(spot).red
        assertTrue("red $red", red < MOSTLY_BLUE_RED)
    }
}
