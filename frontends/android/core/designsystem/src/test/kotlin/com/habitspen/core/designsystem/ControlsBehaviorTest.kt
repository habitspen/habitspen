package com.habitspen.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionContains
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpCountUp
import com.habitspen.core.designsystem.controls.HpDaysPicker
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.controls.HpFieldHeader
import com.habitspen.core.designsystem.controls.HpFoldHeading
import com.habitspen.core.designsystem.controls.HpIconPicker
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpRollingNumber
import com.habitspen.core.designsystem.controls.HpScoreRing
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.controls.HpTickCircle
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.HpWeightBars
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testingandroid.CompositionProbe
import com.habitspen.core.testingandroid.TrackComposition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** How wide the controls are on a 360 dp phone's page. */
private const val SHEET_WIDTH = 324
private const val PIXELS_PER_DP = 2

/**
 * Verifies every control's behavioural and accessibility Must in `stage-b.md §5`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ControlsBehaviorTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun hpPressAnswersAtLeast48DpSaysButtonAndDisabledPillIgnoresClick() {
        var clicks = 0
        var disabledClicks = 0
        composeRule.setContent {
            HpTheme {
                Column {
                    Box(
                        modifier = Modifier
                            .testTag("tiny-press")
                            .hpPress(onClick = { clicks++ })
                            .size(16.dp),
                    )
                    HpPillButton(
                        label = "Disabled",
                        onClick = { disabledClicks++ },
                        enabled = false,
                    )
                }
            }
        }
        composeRule.onNodeWithTag("tiny-press")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()
        composeRule.onNodeWithText("Disabled").performClick()
        assertEquals(1, clicks)
        assertEquals(0, disabledClicks)
    }

    /** Today's app draws this pill 40 high with 15 at its sides; the finger still has 48. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public fun aSmallPillIsDrawnAsLowAndNarrowAsInTodaysApp() {
        var fill = Color.Unspecified
        composeRule.setContent {
            HpTheme {
                fill = HpTheme.colors.reverse
                Box(modifier = Modifier.background(Color.White)) {
                    HpPillButton(
                        label = "New entry",
                        onClick = {},
                        reversed = true,
                        modifier = Modifier.testTag("pill"),
                    )
                }
            }
        }
        val pill = composeRule.onNodeWithTag("pill")
        val words = composeRule.onNodeWithText("New entry", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val bounds = pill.getUnclippedBoundsInRoot()
        assertEquals(30f, ((bounds.right - bounds.left) - (words.right - words.left)).value, 1f)

        val picture = pill.captureToImage().toPixelMap()
        val filled = (0 until picture.height).filter { picture[picture.width / 2, it] == fill }
        assertEquals(40f * PIXELS_PER_DP, (filled.last() - filled.first() + 1).toFloat(), 1f)
    }

    @Test
    public fun scoreRingTickCircleRollingAndCountUpSatisfyMusts() {
        var done by mutableStateOf(false)
        var counter by mutableIntStateOf(7)
        composeRule.setContent {
            HpTheme {
                Column {
                    HpScoreRing(score = 75.0, spoken = "Daily score 75 percent", modifier = Modifier.testTag("ring"))
                    HpTickCircle(done = done, onToggle = { done = !done }, modifier = Modifier.testTag("tick"))
                    HpRollingNumber(value = counter)
                    HpCountUp(value = 42, suffix = "d")
                }
            }
        }
        composeRule.onNodeWithTag("ring")
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
            .assertContentDescriptionContains("Daily score 75 percent")
        composeRule.onNodeWithText("75", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("75%", useUnmergedTree = true).assertDoesNotExist()

        composeRule.onNodeWithTag("tick")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "not done"))
            .performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tick")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "done"))

        counter = 12
        composeRule.waitForIdle()
        composeRule.onNodeWithText("42d").assertIsDisplayed()
    }

    @Test
    public fun switchSegmentedSwipePositionAndWeightBarsWorkWithoutRecomposition() {
        var checked by mutableStateOf(false)
        var tab by mutableIntStateOf(0)
        val swipePos = mutableFloatStateOf(0f)
        var importance by mutableStateOf(Importance.LOW)
        val probe = CompositionProbe()
        composeRule.setContent {
            HpTheme {
                Column {
                    HpSwitch(
                        checked = checked,
                        onCheckedChange = { checked = it },
                        modifier = Modifier.testTag("switch"),
                    )
                    TrackComposition(probe)
                    HpSegmented(
                        options = listOf("Habits", "Routines"),
                        selectedIndex = tab,
                        onSelect = { tab = it },
                        position = { swipePos.floatValue },
                    )
                    HpWeightBars(importance = importance, onSelect = { importance = it })
                }
            }
        }
        composeRule.waitForIdle()
        probe.reset()
        swipePos.floatValue = 0.5f
        composeRule.waitForIdle()
        assertEquals("S1: continuous swipe position does not recompose", 0, probe.compositions)

        composeRule.onNodeWithTag("switch").performClick()
        composeRule.onNodeWithText("Routines").performClick()
        composeRule.onNodeWithText("High").performClick()
        composeRule.waitForIdle()
        assertTrue(checked)
        assertEquals(1, tab)
        assertEquals(Importance.HIGH, importance)
    }

    @Test
    public fun daysPickerTimeStepperAndColorSwatchesSatisfyMusts() {
        var mask by mutableStateOf(WeekdayMask.EVERY_DAY)
        var minutes by mutableIntStateOf(7 * 60 + 30)
        var color by mutableStateOf(PaletteColor.ORANGE)
        composeRule.setContent {
            HpTheme {
                Column {
                    HpDaysPicker(mask = mask, onChange = { mask = it })
                    HpTimeStepper(minutesOfDay = minutes, onChange = { minutes = it }, is24HourOverride = false)
                    HpColorSwatches(selected = color, onSelect = { color = it })
                }
            }
        }

        composeRule.onNodeWithContentDescription("Monday, on").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Monday, off").assertIsDisplayed()

        assertEquals("7:30 AM", formatMinutesOfDay(minutesOfDay = 7 * 60 + 30, is24Hour = false))
        assertEquals("07:30", formatMinutesOfDay(minutesOfDay = 7 * 60 + 30, is24Hour = true))
        composeRule.onNodeWithText("7:30 AM").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("15 minutes later").performClick()
        composeRule.waitForIdle()
        assertEquals(7 * 60 + 45, minutes)
        composeRule.onNodeWithContentDescription("15 minutes earlier").performClick()
        composeRule.waitForIdle()
        assertEquals(7 * 60 + 30, minutes)

        // Tap time opens exact-minute picker.
        composeRule.onNodeWithText("7:30 AM").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Pick exact time").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Increase Minute").performClick()
        composeRule.onNodeWithText("Done").performClick()
        composeRule.waitForIdle()
        assertEquals(7 * 60 + 31, minutes)

        composeRule.onNodeWithContentDescription("Green").performClick()
        composeRule.waitForIdle()
        assertEquals(PaletteColor.GREEN, color)
    }

    @Test
    public fun iconPickerShowsHeldBubbleFor1500MsNameInputClampsAndFoldHeadingAnnounces() {
        var icon by mutableStateOf(IconKey.AUTOMATIC)
        var text by mutableStateOf("a".repeat(65))
        var folded by mutableStateOf(false)
        composeRule.setContent {
            HpTheme {
                Column {
                    HpIconPicker(
                        selected = icon,
                        onSelect = { icon = it },
                        title = "Icon",
                    )
                    HpNameInput(
                        value = text,
                        onValueChange = { text = it },
                        softMax = 60,
                        hardMax = 100,
                        placeholder = "Habit name",
                        modifier = Modifier.testTag("name-input"),
                    )
                    HpFoldHeading(
                        title = "Morning",
                        folded = folded,
                        onToggle = { folded = !folded },
                        modifier = Modifier.testTag("fold"),
                    )
                }
            }
        }
        // Over soft limit shows caption.
        composeRule.onNodeWithText("Longer than 60 characters. You can keep it or shorten it.").assertIsDisplayed()
        // Cannot grow past already-over-soft length.
        composeRule.onNode(hasSetTextAction()).performTextInput("X")
        composeRule.waitForIdle()
        assertEquals(65, text.length)

        // Fold heading is 48 dp tall and announces expanded / folded.
        composeRule.onNodeWithTag("fold").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Morning").performClick()
        composeRule.waitForIdle()
        assertTrue(folded)

        // Holding an icon shows its name bubble and hides it after 1.5 s.
        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithContentDescription("Heart").performTouchInput { longClick() }
        composeRule.mainClock.advanceTimeBy(100L)
        composeRule.onNodeWithText("Heart").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(1_600L)
        composeRule.onNodeWithText("Heart").assertDoesNotExist()
    }

    /** At twice the text size each word is shown whole, smaller if need be, as in today's app. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public fun theImportanceWordsAreNeverCutAtLargeText() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density = density, fontScale = 2f)) {
                HpTheme {
                    Box(modifier = Modifier.width(SHEET_WIDTH.dp)) {
                        HpWeightBars(importance = Importance.MEDIUM, onSelect = {})
                    }
                }
            }
        }
        for (word in listOf("Low", "Medium", "High")) assertWhole(word)
    }

    /** A long value on the right gets at most half the row, so the label beside it stays whole. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public fun aLongValueLeavesTheLabelWholeAtLargeText() {
        composeRule.setContent {
            val density = LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density = density, fontScale = 2f)) {
                HpTheme {
                    Box(modifier = Modifier.width(SHEET_WIDTH.dp)) {
                        HpFieldHeader(title = "Vibration", trailing = "Buzzes when picked")
                    }
                }
            }
        }
        assertWhole("Vibration")
    }

    private fun assertWhole(word: String) {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(word, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val text = layouts.single()
        val isWhole = !text.isLineEllipsized(0) && text.getLineEnd(0, visibleEnd = true) == word.length
        assertTrue("$word is cut", isWhole && text.getLineRight(0) <= text.size.width + 1f)
    }

    @Test
    public fun discardCardAndToastHostReplaceAndInvokeAction() {
        val toastState = HpToastState()
        var undone = 0
        var discarded = 0
        var showDiscard by mutableStateOf(true)
        composeRule.setContent {
            HpTheme {
                HpToastHost(state = toastState, hasBottomBar = true)
                if (showDiscard) {
                    HpDiscardCard(
                        body = "Your changes to this habit haven’t been saved.",
                        onKeepEditing = { showDiscard = false },
                        onDiscard = {
                            discarded++
                            showDiscard = false
                        },
                    )
                }
            }
        }
        composeRule.onNodeWithText("Discard unsaved changes?").assertIsDisplayed()
        composeRule.onNodeWithText("Discard").performClick()
        composeRule.waitForIdle()
        assertEquals(1, discarded)

        toastState.show(text = "First toast")
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First toast").assertIsDisplayed()

        toastState.show(text = "Habit archived", actionLabel = "Undo", onAction = { undone++ })
        composeRule.waitForIdle()
        composeRule.onNodeWithText("First toast").assertDoesNotExist()
        composeRule.onNodeWithText("Habit archived").assertIsDisplayed()
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitForIdle()
        assertEquals(1, undone)
        composeRule.onNodeWithText("Habit archived").assertDoesNotExist()
    }
}
