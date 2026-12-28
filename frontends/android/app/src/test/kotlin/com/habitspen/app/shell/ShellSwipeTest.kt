package com.habitspen.app.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.habitspen.core.designsystem.controls.HpTabSwipe
import com.habitspen.core.designsystem.controls.LocalHpTabSwipe
import com.habitspen.core.designsystem.controls.detectHpSlide
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.CompositionProbe
import com.habitspen.core.testingandroid.TrackComposition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SH-03, S1, S5. Where a swipe lands, and that tabs are kept once they were shown
 * (`home_shell.dart` `_onTabDragEnd`, stage-b.md §6.2 and §7).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ShellSwipeTest {

    @get:Rule
    public val composeRule = createComposeRule()

    private val thrownAway = mutableListOf<HomeTab>()
    private val built = mutableListOf<HomeTab>()
    private val tilesProbe = CompositionProbe()

    private fun showShell(start: HomeTab, level: MotionLevel = MotionLevel.FULL, busy: HomeTab? = null) {
        composeRule.setContent {
            HpTheme(motion = HpMotion(level)) {
                HomeShell(
                    modifier = Modifier.testTag("shell"),
                    initialTab = start,
                    openPart = { tab -> {}.takeIf { tab == busy } },
                ) { tab, _ ->
                    if (tab == HomeTab.TILES) TrackComposition(tilesProbe)
                    DisposableEffect(Unit) {
                        built += tab
                        onDispose { thrownAway += tab }
                    }
                    Box(modifier = Modifier.fillMaxSize()) { BasicText(text = "Body ${tab.name}") }
                }
            }
        }
        composeRule.waitForIdle()
    }

    @Test
    public fun journalFlickWithOnlyDownAndUpReachesStats() {
        showShell(HomeTab.JOURNAL)
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.85f, y = centerY))
            updatePointerTo(pointerId = 0, position = Offset(x = width * 0.15f, y = centerY))
            advanceEventTime(8L)
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Body STATS").assertIsDisplayed()
    }

    @Test
    public fun liftingAfterVerticalMovementDoesNotTurnThePage() {
        showShell(HomeTab.JOURNAL)
        composeRule.onNodeWithTag("shell").performTouchInput {
            // Start above the Settings button in the tab bar.
            down(Offset(x = width * 0.85f, y = height * 0.75f))
            updatePointerTo(pointerId = 0, position = Offset(x = width * 0.15f, y = height * 0.05f))
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Body JOURNAL").assertIsDisplayed()
    }

    @Test
    public fun flickBackCancelsTheDragAndStaysOnTheTab() {
        showShell(HomeTab.TILES)
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.9f, y = height * 0.4f))
            repeat(10) { moveBy(Offset(x = -width * 0.05f, y = 0f), delayMillis = 30L) }
            repeat(4) { moveBy(Offset(x = width * 0.03f, y = 0f), delayMillis = 10L) }
            up()
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Body TILES").assertIsDisplayed()
    }

    @Test
    public fun aRowInsideATabCanHandItsDragToTheTabs() {
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                HomeShell(modifier = Modifier.testTag("shell")) { tab, _ ->
                    Box(modifier = Modifier.fillMaxSize().handsOn(LocalHpTabSwipe.current)) {
                        BasicText(text = "Body ${tab.name}")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Slow and held still before it lifts, so only the distance can turn the tab. The row moves
        // with its page while it drags, and must still read the whole way the finger went.
        val shell = composeRule.onNodeWithTag("shell")
        shell.performTouchInput { down(Offset(x = width * 0.9f, y = height * 0.4f)) }
        repeat(20) {
            shell.performTouchInput { moveBy(Offset(x = -width * 0.022f, y = 0f), delayMillis = 30L) }
            composeRule.waitForIdle()
        }
        shell.performTouchInput {
            advanceEventTime(200L)
            up()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Body TILES").assertIsDisplayed()
    }

    /** A row that wants every drag for itself and passes it all on, as the Routine cards do at their end. */
    private fun Modifier.handsOn(tabs: HpTabSwipe?): Modifier = pointerInput(tabs) {
        if (tabs == null) return@pointerInput
        detectHpSlide(
            mayStart = { true },
            onStart = tabs.start,
            onDrag = tabs.dragBy,
            onEnd = tabs.end,
        )
    }

    private fun swipeToTheNextTab() {
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.9f, y = height * 0.4f))
            repeat(10) { moveBy(Offset(x = -width * 0.06f, y = 0f), delayMillis = 20L) }
            up()
        }
        composeRule.waitForIdle()
    }

    @Test
    public fun reorderStopsSwipingOnItsOwnTabOnly() {
        showShell(HomeTab.TILES, busy = HomeTab.TILES)
        swipeToTheNextTab()
        composeRule.onNodeWithText("Body TILES").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Journal, tab 3 of 5").performClick()
        composeRule.waitForIdle()
        swipeToTheNextTab()
        composeRule.onNodeWithText("Body STATS").assertIsDisplayed()
    }

    @Test
    public fun aTapOnAFarTabKeepsTheOldOneAndBuildsNothingBetween() {
        showShell(HomeTab.TODAY)
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Stats, tab 4 of 5").performClick()
        composeRule.mainClock.advanceTimeBy(SHELL_TAP_SLIDE_MS + 100L)
        composeRule.onNodeWithText("Body STATS").assertIsDisplayed()
        assertEquals("tabs thrown away", emptyList<HomeTab>(), thrownAway)
        assertEquals("tabs built", listOf(HomeTab.TODAY, HomeTab.STATS), built)
    }

    @Test
    public fun theOtherTabsAreBuiltInQuietMomentsAfterTheStart() {
        showShell(HomeTab.TODAY)
        composeRule.mainClock.advanceTimeBy(10_000L)
        composeRule.waitForIdle()
        assertEquals(HomeTab.entries.toSet(), built.toSet())
        composeRule.onNodeWithText("Body TODAY").assertIsDisplayed()
    }

    @Test
    public fun draggingDoesNotRecomposeTheTab() {
        showShell(HomeTab.TILES)
        tilesProbe.reset()
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.9f, y = height * 0.4f))
            repeat(20) { moveBy(Offset(x = -width * 0.02f, y = 0f)) }
        }
        composeRule.waitForIdle()
        assertEquals("S1", 0, tilesProbe.compositions)
    }

    @Test
    public fun reduceMotionMovesNothingUntilTheFingerLetsGo() {
        showShell(start = HomeTab.TILES, level = MotionLevel.FADES)
        composeRule.onNodeWithTag("shell").performTouchInput {
            down(Offset(x = width * 0.9f, y = height * 0.4f))
            repeat(10) { moveBy(Offset(x = -width * 0.05f, y = 0f), delayMillis = 30L) }
        }
        composeRule.waitForIdle()
        assertTrue("nothing built while dragging: $built", HomeTab.JOURNAL !in built)
        composeRule.onNodeWithTag("shell").performTouchInput { up() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Body JOURNAL").assertIsDisplayed()
    }

    @Test
    public fun anIconStartsItsMovementInTheVeryFrameItsTabIsChosen() {
        var isSelected by mutableStateOf(false)
        val seen = mutableListOf<Float>()
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                seen += rememberChosenClock(isSelected = isSelected, totalMs = 880).value
            }
        }
        composeRule.waitForIdle()
        assertTrue("at rest: $seen", seen.all { it == 1f })

        seen.clear()
        isSelected = true
        composeRule.waitForIdle()
        assertEquals("no frame of the finished icon first", 0f, seen.first(), 0f)
        assertEquals(1f, seen.last(), 0f)
    }
}
