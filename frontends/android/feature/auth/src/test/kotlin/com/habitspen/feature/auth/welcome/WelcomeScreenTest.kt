package com.habitspen.feature.auth.welcome

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private const val PILL = "Perfect day"

/** Welcome as a person meets it (AC-01, `welcome_screen_test.dart`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class WelcomeScreenTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val day = LocalDate.of(2026, 12, 23)
    private var state by mutableStateOf(WelcomeUiState(today = day))
    private var starts = 0
    private var logIns = 0
    private val ticks = mutableListOf<HapticTick>()

    private fun hear(event: WelcomeEvent) {
        when (event) {
            is WelcomeEvent.TickDemo -> state = state.ticked(event.habit, on = day)
            is WelcomeEvent.DemoPlayed -> state = state.played(event.readDone, on = day)
            WelcomeEvent.StartWithoutAccount -> starts++
            WelcomeEvent.Shown -> Unit
        }
    }

    private fun show(motion: MotionLevel, fontScale: Float = 1f) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            HpTheme(motion = HpMotion(motion), haptics = HpHaptics(enabled = true) { ticks += it }) {
                val density = Density(density = LocalDensity.current.density, fontScale = fontScale)
                CompositionLocalProvider(LocalDensity provides density) {
                    WelcomeScreen(state = state, onEvent = ::hear, onLogIn = { logIns++ })
                }
            }
        }
        pass(0)
    }

    private fun pass(ms: Long) {
        compose.mainClock.advanceTimeBy(ms)
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
    }

    private fun score(score: Int) {
        compose.onNodeWithContentDescription("Daily score $score").assertIsDisplayed()
    }

    private fun pill(shown: Boolean) {
        compose.onAllNodesWithText(PILL).assertCountEquals(if (shown) 1 else 0)
    }

    @Test
    public fun itSaysWhatItIsAndOffersTwoWaysIn() {
        show(MotionLevel.NONE)

        for (text in listOf("Today", "Dec.", "Drink water", "Read 10 pages")) {
            compose.onNodeWithText(text).assertExists()
        }
        compose
            .onNodeWithText("Tick it off, watch your day fill up, and write a line about how it went.")
            .assertExists()
        compose.onNodeWithText("One small habit\na day.").assertExists()
        compose.onNodeWithContentDescription("Start without an account").assertIsEnabled()
        compose.onNodeWithContentDescription("Log in or sign up").performClick()
        compose.onNodeWithContentDescription("Tick Drink water").assertExists()
        compose.onNodeWithContentDescription("Tick Read 10 pages").assertExists()
        compose.onAllNodes(hasScrollAction()).assertCountEquals(0)
        // The preview's icons lead nowhere, so they aren't buttons: two circles and the two ways in are.
        compose.onAllNodes(hasClickAction()).assertCountEquals(4)
        score(50)
        pill(shown = false)
        assertEquals(1, logIns)
    }

    @Test
    public fun theDemonstrationTicksCelebratesAndStartsOver() {
        show(MotionLevel.FULL)
        score(50)

        pass(2_200)
        score(100)
        pill(shown = false)
        pass(1_200)
        pill(shown = true)

        pass(2_900)
        score(50)
        pass(400)
        pill(shown = false)

        pass(1_900)
        score(100)
    }

    @Test
    public fun aTickEndsTheDemonstrationForGood() {
        show(MotionLevel.FULL)
        pass(600)
        compose.onNodeWithContentDescription("Tick Read 10 pages").performClick()
        pass(1_000)
        score(100)
        pill(shown = true)
        assertEquals(listOf(HapticTick.LIGHT), ticks)

        pass(7_000)
        score(100)
        pill(shown = true)

        compose.onNodeWithContentDescription("Tick Drink water").performClick()
        pass(400)
        score(50)
        pill(shown = false)
    }

    @Test
    public fun withReducedMotionNothingPlaysAndATickCelebratesAtOnce() {
        show(MotionLevel.FADES)
        pass(3_600)
        score(50)

        compose.onNodeWithContentDescription("Tick Read 10 pages").performClick()
        pass(0)
        score(100)
        pill(shown = true)
    }

    @Test
    public fun whileItIsSetUpNothingAnswers() {
        show(MotionLevel.NONE)
        val before = compose.onNodeWithContentDescription("Start without an account").getUnclippedBoundsInRoot()
        compose.onNodeWithContentDescription("Start without an account").performClick()
        assertEquals(1, starts)

        state = state.copy(isStarting = true)
        pass(0)
        val button = compose.onNodeWithContentDescription("Setting up")
        val now = button.getUnclippedBoundsInRoot()
        assertEquals(before.right - before.left, now.right - now.left)
        button.assertIsNotEnabled().performClick()
        compose.onNodeWithContentDescription("Log in or sign up").assertIsNotEnabled().performClick()

        assertEquals(1, starts)
        assertEquals(0, logIns)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    public fun bothButtonsFitOnTheSmallestPhoneAtTwiceTheText() {
        RuntimeEnvironment.setQualifiers("w320dp-h568dp-xhdpi")
        show(MotionLevel.NONE, fontScale = 2f)

        for (name in listOf("Start without an account", "Log in or sign up")) {
            val bounds = compose.onNodeWithContentDescription(name).getUnclippedBoundsInRoot()
            assertTrue("$name $bounds", bounds.left >= 0.dp && bounds.right <= 320.dp && bounds.bottom <= 568.dp)
            assertTrue("$name $bounds", bounds.bottom - bounds.top >= 48.dp)
        }
        compose.onNodeWithText("One small habit\na day.").assertIsDisplayed()
    }
}
