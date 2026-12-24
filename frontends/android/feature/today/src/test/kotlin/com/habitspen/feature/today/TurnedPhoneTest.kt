package com.habitspen.feature.today

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ROW = "Drink water, not done"

/** Android builds the screen anew when the phone turns; what is open on Today stays open. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xhdpi")
public class TurnedPhoneTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = 1200)

    private val compose: ComposeContentTestRule get() = rule.compose
    private val phone = StateRestorationTester(rule.compose)
    private var state by mutableStateOf(todaySample())

    private fun show() {
        phone.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                TodayScreen(
                    state = state,
                    onEvent = {},
                    navigation = TodayNavigation({}, {}, {}, {}),
                    navigationInset = 0.dp,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun turn() {
        phone.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
    }

    private fun card(name: String, says: String) =
        compose.onNode(hasContentDescription("$name, ", substring = true) and hasContentDescription(says, true))

    @Test
    public fun anOpenRoutineCardStaysOpen() {
        show()
        card("Midday reset", says = ", tap to open").performClick()
        compose.onNodeWithContentDescription(ROW).assertIsDisplayed()

        turn()

        compose.onNodeWithContentDescription(ROW).assertIsDisplayed()
    }

    @Test
    public fun theCardInTheMiddleStaysThere() {
        show()
        compose.onNode(hasContentDescription("Routine 2 of 3", substring = true))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
        compose.waitForIdle()
        compose.onNode(hasContentDescription("Edit Evening routine")).assertIsDisplayed()

        turn()

        compose.onNode(hasContentDescription("Edit Evening routine")).assertIsDisplayed()
        compose.onAllNodesWithContentDescription("Edit Midday reset routine").assertCountEquals(0)
    }

    /** The day can change while the screen is gone, as at midnight: its own Routine comes to the middle. */
    @Test
    public fun anotherDayMeanwhileClosesTheCard() {
        show()
        card("Midday reset", says = ", tap to open").performClick()
        compose.waitForIdle()

        state = state.copy(day = DAY.plusDays(1))
        turn()

        compose.onAllNodesWithContentDescription(ROW).assertCountEquals(0)
    }

    @Test
    public fun theCalendarStaysOpenOnItsMonth() {
        show()
        compose.onNodeWithContentDescription("Open month calendar").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Next month").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("January 2027").assertIsDisplayed()

        turn()

        compose.onNodeWithContentDescription("Close month calendar").assertIsDisplayed()
        compose.onNodeWithText("January 2027").assertIsDisplayed()
    }
}
