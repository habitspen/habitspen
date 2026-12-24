package com.habitspen.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val MIDWAY_MS = 120L
private const val WIDTH = 360f

private data object Below : NavKey

private data object Above : NavKey

/** How a page comes over another, at each level of motion (stage-c.md §3.5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-mdpi")
public class PageTransitionTest {

    @get:Rule
    public val compose = createComposeRule()

    private val stack = mutableStateListOf<NavKey>(Below)

    private fun show(level: MotionLevel, isGlass: Boolean = false) {
        val motion = HpMotion(level)
        compose.setContent {
            NavDisplay(
                backStack = stack,
                onBack = {},
                transitionSpec = { pageForward(motion, isGlass) },
                popTransitionSpec = { pageBack(motion, isGlass) },
                entryProvider = entryProvider {
                    entry<Below> { Box(Modifier.fillMaxSize().testTag("below")) }
                    entry<Above> { Box(Modifier.fillMaxSize().testTag("above")) }
                },
            )
        }
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun step(change: () -> Unit) {
        compose.runOnIdle {
            change()
            Snapshot.sendApplyNotifications()
        }
        // The new page is composed, then measured, and only then starts to move.
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeBy(MIDWAY_MS)
    }

    private fun left(tag: String): Float = compose.onNodeWithTag(tag).fetchSemanticsNode().positionInRoot.x

    @Test
    public fun `a page slides over the whole width while the one below moves aside, and back`() {
        show(MotionLevel.FULL)

        step { stack.add(Above) }
        assertTrue(left("above") > 0f && left("above") < WIDTH)
        assertTrue(left("below") < 0f && left("below") > -WIDTH / 4)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        assertEquals(0f, left("above"), 0f)
        compose.onNodeWithTag("below").assertDoesNotExist()

        step { stack.removeAt(stack.lastIndex) }
        assertTrue(left("above") > 0f)
        assertTrue(left("below") < 0f)
    }

    @Test
    public fun `over glass a page comes only a short way`() {
        show(MotionLevel.FULL, isGlass = true)

        step { stack.add(Above) }

        assertTrue(left("above") > 0f && left("above") < WIDTH * 0.18f)
    }

    @Test
    public fun `with Reduce motion nothing slides`() {
        show(MotionLevel.FADES)

        step { stack.add(Above) }

        assertEquals(0f, left("above"), 0f)
    }

    @Test
    public fun `with Remove animations the page is there at once`() {
        show(MotionLevel.NONE)

        compose.runOnIdle {
            stack.add(Above)
            Snapshot.sendApplyNotifications()
        }
        // Less than the shortest movement there is.
        compose.mainClock.advanceTimeBy(MIDWAY_MS)

        assertEquals(0f, left("above"), 0f)
        compose.onNodeWithTag("below").assertDoesNotExist()
    }
}
