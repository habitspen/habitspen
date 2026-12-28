package com.habitspen.feature.auth.lock

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ThemeId
import com.habitspen.core.security.LockProblem
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.testingandroid.hasGlassTopLine
import com.habitspen.feature.auth.navigation.LockScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TITLE = "Habits Pen is locked."
private const val LINE = "Use your fingerprint to open it."
private const val UNLOCK = "Unlock"

/** The page over a locked app: its words, its one button, and how it looks (stage-d.md §4.4). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class LockScreenTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var taps = 0

    private fun show(problem: LockProblem? = null, isAsking: Boolean = false) {
        rule.compose.setContent {
            HpTheme { LockScreen(problem = problem, isAsking = isAsking, onUnlock = { taps++ }) }
        }
    }

    @Test
    public fun `it says the app is locked, and the button asks`() {
        show()

        rule.compose.onNodeWithText(TITLE).assertIsDisplayed()
        rule.compose.onNodeWithText(LINE).assertIsDisplayed()
        rule.compose.onNodeWithText("Tap to unlock").assertIsDisplayed()
        rule.compose.onNodeWithContentDescription(UNLOCK).performClick()

        assertEquals(1, taps)
    }

    @Test
    public fun `on Liquid Glass the button has the light line along its top`() {
        rule.compose.setContent {
            HpTheme(theme = ThemeId.GLASS, motion = HpMotion(MotionLevel.NONE)) {
                LockScreen(problem = null, isAsking = false, onUnlock = {})
            }
        }

        assertTrue(rule.compose.onNodeWithContentDescription(UNLOCK).hasGlassTopLine())
    }

    @Test
    public fun `a problem takes the line's place`() {
        show(problem = LockProblem.LOCKED_OUT)

        rule.compose.onNodeWithText("Too many tries. Wait a moment, or use your phone's PIN, pattern or password.")
            .assertIsDisplayed()
        rule.compose.onNodeWithText(LINE).assertDoesNotExist()
    }

    @Test
    public fun `while Android's question is open the button waits`() {
        show(isAsking = true)

        rule.compose.onNodeWithContentDescription(UNLOCK).assertIsNotEnabled()
    }

    @Test
    public fun `the page in every theme and in large text`() {
        rule.captureMatrix(baseName = "d4_lock") { LockScreen(problem = null, isAsking = false, onUnlock = {}) }
    }

    @Test
    public fun `the page after a phone without a screen lock`() {
        rule.capture(name = "d4_lock_problem") {
            LockScreen(problem = LockProblem.NOT_SET_UP, isAsking = false, onUnlock = {})
        }
    }
}
