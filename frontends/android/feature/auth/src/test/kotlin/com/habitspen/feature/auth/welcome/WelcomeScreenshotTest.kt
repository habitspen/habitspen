package com.habitspen.feature.auth.welcome

import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

/** Welcome in every theme, at 2× text, on a tall phone and while it sets the app up (stage-b.md §8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class WelcomeScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val fresh = WelcomeUiState(today = LocalDate.of(2026, 12, 23))
    private val perfect = fresh.ticked(DemoHabit.READ, on = fresh.today)

    @Test
    public fun welcome() {
        rule.captureMatrix(baseName = "b8_welcome") {
            WelcomeScreen(state = fresh, onEvent = {}, onLogIn = {})
        }
    }

    @Test
    public fun starting() {
        rule.capture(name = "b8_welcome_starting", motionLevel = MotionLevel.NONE) {
            WelcomeScreen(state = perfect.copy(isStarting = true), onEvent = {}, onLogIn = {})
        }
    }

    @Test
    public fun perfectInTheDark() {
        rule.capture(name = "b8_welcome_perfect_dark", theme = ThemeId.DARK, motionLevel = MotionLevel.NONE) {
            WelcomeScreen(state = perfect, onEvent = {}, onLogIn = {})
        }
    }
}

/** The roomy sizes, on a phone as tall as the A15. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
public class WelcomeTallScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = 800)

    @Test
    public fun perfect() {
        val fresh = WelcomeUiState(today = LocalDate.of(2026, 12, 23))
        rule.capture(name = "b8_welcome_tall", motionLevel = MotionLevel.NONE) {
            WelcomeScreen(state = fresh.ticked(DemoHabit.READ, on = fresh.today), onEvent = {}, onLogIn = {})
        }
    }
}
