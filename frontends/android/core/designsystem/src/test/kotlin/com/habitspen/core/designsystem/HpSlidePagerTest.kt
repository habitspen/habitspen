package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HP_SLIDE_EDGE_STRETCH
import com.habitspen.core.designsystem.controls.HpSlidePager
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

private const val PAGER_WIDTH_DP = 300f

/**
 * Port of `frontends/mobile/test/slide_pager_test.dart` (`stage-b.md §5 & §9`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HpSlidePagerTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun midDragFollowsFingerSideBySideAndInterpolatesHeight() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(1)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            down(center)
            repeat(6) { moveBy(Offset(x = -25.dp.toPx(), y = 0f)) }
        }
        composeRule.waitForIdle()

        val shown = composeRule.onNodeWithTag("page-1").getUnclippedBoundsInRoot()
        val incoming = composeRule.onNodeWithTag("page-2").getUnclippedBoundsInRoot()
        assertTrue("page 1 moved left with finger: ${shown.left}", shown.left < (-60).dp)
        assertEquals(shown.right.value, incoming.left.value, 1.5f)
        composeRule.onNodeWithTag("page-0").assertDoesNotExist()
        composeRule.onNodeWithTag("page-3").assertDoesNotExist()

        val pagerHeight = composeRule.onNodeWithTag("pager").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertTrue(
            "height interpolated between 60 and 100 dp: $pagerHeight",
            pagerHeight > 65.dp && pagerHeight < 98.dp,
        )
        assertTrue("nothing settles while dragging", settled.isEmpty())

        composeRule.onNodeWithTag("pager").performTouchInput { up() }
        composeRule.waitForIdle()
    }

    @Test
    public fun shortSlowDragReboundsAndPast35PercentTurnsOnce() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(1)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            swipeLeft(startX = centerX, endX = centerX - 70.dp.toPx(), durationMillis = 900L)
        }
        composeRule.waitForIdle()
        assertTrue("short slow drag springs back", settled.isEmpty())
        assertEquals(0f, composeRule.onNodeWithTag("page-1").getUnclippedBoundsInRoot().left.value, 1f)

        composeRule.onNodeWithTag("pager").performTouchInput {
            swipeLeft(startX = centerX + 60.dp.toPx(), endX = centerX - 110.dp.toPx(), durationMillis = 900L)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(2), settled)
        assertEquals(0f, composeRule.onNodeWithTag("page-2").getUnclippedBoundsInRoot().left.value, 1f)
        val height = composeRule.onNodeWithTag("pager").getUnclippedBoundsInRoot().let { it.bottom - it.top }
        assertEquals(100f, height.value, 1f)
    }

    @Test
    public fun quickFlickTurnsPageEvenWhenShort() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(1)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            swipeRight(startX = centerX - 40.dp.toPx(), endX = centerX + 40.dp.toPx(), durationMillis = 80L)
        }
        composeRule.waitForIdle()
        assertEquals(listOf(0), settled)
        composeRule.onNodeWithTag("page-0").assertIsDisplayed()
    }

    /** While a slow phone is busy the last stretch comes only with the lifting of the finger. */
    @Test
    public fun wayThatComesWithTheLiftingFingerCounts() {
        val settled = mutableListOf<Int>()
        composeRule.setContent {
            PagerHarness(current = 1, motion = HpMotion(MotionLevel.FULL), onSettled = { settled.add(it) })
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            val start = Offset(x = 40.dp.toPx(), y = centerY)
            down(start)
            moveTo(start + Offset(x = 30.dp.toPx(), y = 0f), delayMillis = 10L)
            updatePointerTo(pointerId = 0, position = start + Offset(x = 180.dp.toPx(), y = 0f))
            advanceEventTime(80L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(0), settled)
    }

    /** A slow phone hands a whole flick over in one piece, with the finger's way in its history. */
    // Reason: moveWithHistory is the only way to send such a flick in a test.
    @OptIn(ExperimentalTestApi::class)
    @Test
    public fun flickThatArrivesInOnePieceTurnsThePage() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(1)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            val start = Offset(x = 40.dp.toPx(), y = centerY)
            down(start)
            updatePointerTo(pointerId = 0, position = start + Offset(x = 180.dp.toPx(), y = 0f))
            moveWithHistory(
                relativeHistoricalTimes = listOf(-60L, -40L, -20L),
                historicalCoordinates = listOf(45.dp, 90.dp, 135.dp).map { start + Offset(x = it.toPx(), y = 0f) },
                delayMillis = 80L,
            )
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(0), settled)
    }

    @Test
    public fun flickBackCancelsADragPastTheTurningPoint() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(1)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            down(centerRight)
            repeat(12) { moveBy(Offset(x = -width * 0.05f, y = 0f), delayMillis = 30L) }
            repeat(4) { moveBy(Offset(x = width * 0.03f, y = 0f), delayMillis = 10L) }
            up()
        }
        composeRule.waitForIdle()
        assertTrue("a flick back stays on the page: $settled", settled.isEmpty())
        assertEquals(0f, composeRule.onNodeWithTag("page-1").getUnclippedBoundsInRoot().left.value, 1f)
    }

    @Test
    public fun oneLongDragPassesSeveralPagesAndReportsOnlyTheLast() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(0)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            down(centerRight)
            repeat(42) { moveBy(Offset(x = -width * 0.05f, y = 0f), delayMillis = 30L) }
            advanceEventTime(300L)
            up()
        }
        composeRule.waitForIdle()
        assertEquals(listOf(2), settled)
        assertEquals(0f, composeRule.onNodeWithTag("page-2").getUnclippedBoundsInRoot().left.value, 1f)
    }

    @Test
    public fun pastFirstPageStretchesWithin12PercentAndRebounds() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(0)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = {
                    settled.add(it)
                    current = it
                },
            )
        }

        composeRule.onNodeWithTag("pager").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(x = 30.dp.toPx(), y = 0f)) }
        }
        composeRule.waitForIdle()

        val left = composeRule.onNodeWithTag("page-0").getUnclippedBoundsInRoot().left.value
        assertTrue("stretched right: $left", left > 0f)
        assertTrue("bounded by 12% of width: $left", left <= HP_SLIDE_EDGE_STRETCH * PAGER_WIDTH_DP + 1f)

        composeRule.onNodeWithTag("pager").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(0f, composeRule.onNodeWithTag("page-0").getUnclippedBoundsInRoot().left.value, 1f)
        assertTrue(settled.isEmpty())
    }

    @Test
    public fun farOutsideJumpGlidesStraightToTargetSkippingIntermediates() {
        val settled = mutableListOf<Int>()
        var current by mutableIntStateOf(0)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FULL),
                onSettled = { settled.add(it) },
            )
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        current = 4
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(150L)
        composeRule.mainClock.advanceTimeByFrame()

        composeRule.onNodeWithTag("page-0").assertExists()
        composeRule.onNodeWithTag("page-4").assertExists()
        composeRule.onNodeWithTag("page-1").assertDoesNotExist()
        composeRule.onNodeWithTag("page-2").assertDoesNotExist()
        composeRule.onNodeWithTag("page-3").assertDoesNotExist()

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0f, composeRule.onNodeWithTag("page-4").getUnclippedBoundsInRoot().left.value, 1f)
        composeRule.onNodeWithTag("page-0").assertDoesNotExist()
        assertTrue("outside jump does not fire onSettled", settled.isEmpty())
    }

    @Test
    public fun reducedMotionJumpsAtOnce() {
        var current by mutableIntStateOf(0)
        composeRule.setContent {
            PagerHarness(
                current = current,
                motion = HpMotion(MotionLevel.FADES),
                onSettled = {},
            )
        }
        composeRule.waitForIdle()

        current = 3
        composeRule.waitForIdle()
        assertEquals(0f, composeRule.onNodeWithTag("page-3").getUnclippedBoundsInRoot().left.value, 1f)
        composeRule.onNodeWithTag("page-0").assertDoesNotExist()
    }
}

@Composable
private fun PagerHarness(current: Int, motion: HpMotion, onSettled: (Int) -> Unit) {
    HpTheme(motion = motion) {
        Box(modifier = Modifier.width(PAGER_WIDTH_DP.dp)) {
            HpSlidePager(
                current = current,
                prev = { p -> if (p > 0) p - 1 else null },
                next = { p -> if (p < 4) p + 1 else null },
                compare = { a, b -> a.compareTo(b) },
                onSettled = onSettled,
                modifier = Modifier.testTag("pager"),
            ) { page ->
                Box(
                    modifier = Modifier
                        .testTag("page-$page")
                        .fillMaxWidth()
                        .height(if (page == 2) 100.dp else 60.dp),
                ) {
                    BasicText(text = page.toString())
                }
            }
        }
    }
}
