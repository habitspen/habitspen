package com.habitspen.app.shell

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.CompositionProbe
import com.habitspen.core.testingandroid.TrackComposition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SH-02, SH-03, SH-04, S1, S5. Verifies `HomeShell` tab taps, multi-tab swipe, outer edge give,
 * Back hierarchy, hidden-tab inactivity, and zero recomposition during drag (`stage-b.md §7 & §9`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ShellTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun tapSwitchesTabFiresLightTickAnnouncesTabPositionAndBackReturnsToToday() {
        val ticks = mutableListOf<HapticTick>()
        val activeMap = mutableMapOf<HomeTab, Boolean>()
        var reselected = 0
        var triggerBack: (() -> Unit)? = null

        composeRule.setContent {
            val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            triggerBack = { backDispatcher?.onBackPressed() }
            HpTheme(
                motion = HpMotion(MotionLevel.FULL),
                haptics = HpHaptics(enabled = true) { ticks.add(it) },
            ) {
                HomeShell(
                    onReselectToday = { reselected++ },
                ) { tab, isActive ->
                    activeMap[tab] = isActive
                    Box(modifier = Modifier.fillMaxSize().testTag("tab-${tab.name}")) {
                        BasicText(text = "Tab ${tab.name}")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // S5: only Today is shown on start; the others are not composed yet.
        assertEquals(true, activeMap[HomeTab.TODAY])
        composeRule.onNodeWithTag("tab-SETTINGS").assertDoesNotExist()

        // Re-selecting Today invokes onReselectToday.
        // A screen reader says each tab once: its drawn word adds nothing of its own.
        composeRule.onNodeWithContentDescription("Today, tab 1 of 5")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Text))
        composeRule.onNodeWithContentDescription("Today, tab 1 of 5").performClick()
        assertEquals(1, reselected)

        // Tap Settings -> light tick, Settings shown, Today kept but hidden.
        composeRule.onNodeWithContentDescription("Settings, tab 5 of 5").performClick()
        composeRule.waitForIdle()
        assertTrue(ticks.contains(HapticTick.LIGHT))
        composeRule.onNodeWithText("Tab SETTINGS").assertIsDisplayed()
        assertEquals(true, activeMap[HomeTab.SETTINGS])
        assertEquals(false, activeMap[HomeTab.TODAY])
        composeRule.onNodeWithTag("tab-TODAY").assertIsNotDisplayed()

        // System Back from Settings returns to Today.
        composeRule.runOnIdle { checkNotNull(triggerBack).invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tab TODAY").assertIsDisplayed()
        assertEquals(true, activeMap[HomeTab.TODAY])
    }

    /**
     * 10 above the icon, 30 for it, 4, one line of 16.1 and 9 below make the bar; a tab also takes
     * the taps of the 12 under it, as in today's app.
     */
    @Test
    public fun theBarIsAsTallAsTodaysAppsAndATabReachesBelowIt() {
        composeRule.setContent { HpTheme { HomeShell { _, _ -> } } }
        composeRule.waitForIdle()

        val tab = composeRule.onNodeWithContentDescription("Today, tab 1 of 5").getUnclippedBoundsInRoot()

        assertEquals(81.1f, (tab.bottom - tab.top).value, 0.5f)
        assertEquals(640f, tab.bottom.value, 0.5f)
    }

    @Test
    public fun swipeCrossesMultipleTabsTicksAtBoundariesAndDoesNotRecomposeTabBody() {
        val ticks = mutableListOf<HapticTick>()
        val todayProbe = CompositionProbe()

        composeRule.setContent {
            HpTheme(
                motion = HpMotion(MotionLevel.FULL),
                haptics = HpHaptics(enabled = true) { ticks.add(it) },
            ) {
                HomeShell(modifier = Modifier.testTag("shell")) { tab, _ ->
                    if (tab == HomeTab.TODAY) TrackComposition(todayProbe)
                    Box(modifier = Modifier.fillMaxSize().testTag("tab-${tab.name}")) {
                        BasicText(text = "Body ${tab.name}")
                    }
                }
            }
        }
        composeRule.waitForIdle()
        todayProbe.reset()

        // Drag right-to-left across 2 full widths to jump from Today (0) -> Journal (2).
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.9f, y = height * 0.4f))
            repeat(24) { moveBy(Offset(x = -30.dp.toPx(), y = 0f)) }
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Body JOURNAL").assertIsDisplayed()
        assertTrue("expected boundary ticks during multi-tab swipe: $ticks", ticks.size >= 2)
        assertTrue("Today only learns that it is hidden now", todayProbe.compositions <= 1)
    }

    @Test
    public fun outerEdgeSwipeRespects8PercentCapAndRebounds() {
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                HomeShell(modifier = Modifier.testTag("shell")) { tab, _ ->
                    Box(modifier = Modifier.fillMaxSize().testTag("tab-${tab.name}")) {
                        BasicText(text = tab.name)
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.2f, y = height * 0.4f))
            repeat(10) { moveBy(Offset(x = 30.dp.toPx(), y = 0f)) }
        }
        composeRule.waitForIdle()
        val leftDp = composeRule.onNodeWithTag("tab-TODAY").getUnclippedBoundsInRoot().left.value
        assertTrue("stretched right past edge: $leftDp", leftDp > 0f)
        assertTrue("outer edge capped at 8% of 360 dp: $leftDp", leftDp <= 360f * SHELL_EDGE_GIVE + 1.5f)

        composeRule.onNodeWithTag("shell").performTouchInput { up() }
        composeRule.waitForIdle()
        assertEquals(0f, composeRule.onNodeWithTag("tab-TODAY").getUnclippedBoundsInRoot().left.value, 1f)
    }

    @Test
    public fun tabBackHandlerRunsBeforeSwitchingToToday() {
        var overlayOpen by mutableStateOf(true)
        var closings = 0
        val close = {
            closings++
            overlayOpen = false
        }
        var triggerBack: (() -> Unit)? = null
        composeRule.setContent {
            val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            triggerBack = { backDispatcher?.onBackPressed() }
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HomeShell(
                    initialTab = HomeTab.TILES,
                    openPart = { tab -> close.takeIf { tab == HomeTab.TILES && overlayOpen } },
                ) { tab, _ ->
                    Box(modifier = Modifier.fillMaxSize()) { BasicText(text = "Tab ${tab.name}") }
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tab TILES").assertIsDisplayed()
        assertEquals("nothing closes before Back is pressed", 0, closings)

        // First Back closes the open tab overlay and stays on Tiles.
        composeRule.runOnIdle { checkNotNull(triggerBack).invoke() }
        composeRule.waitForIdle()
        assertFalse(overlayOpen)
        composeRule.onNodeWithText("Tab TILES").assertIsDisplayed()

        // Second Back switches to Today.
        composeRule.runOnIdle { checkNotNull(triggerBack).invoke() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Tab TODAY").assertIsDisplayed()
    }
}
