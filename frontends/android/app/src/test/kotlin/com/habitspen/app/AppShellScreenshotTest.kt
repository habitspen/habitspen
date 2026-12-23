package com.habitspen.app

import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.notyet.NotYetTabScreen
import com.habitspen.app.notyet.SettingsTestCardScreen
import com.habitspen.app.shell.HomeShell
import com.habitspen.app.shell.HomeTab
import com.habitspen.app.shell.hpBottomBarClearance
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for `:app` shell, Settings "For testing" card, and `CannotOpenScreen`
 * across all four themes and 2× text (`stage-b.md §8`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AppShellScreenshotTest {

    @get:Rule
    public val screenshotRule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun homeShellAcrossAllThemesAndLargeText() {
        screenshotRule.captureMatrix(baseName = "b3_home_shell") {
            HomeShell { tab, _ -> NotYetTabScreen(title = tab.name, bottomInset = hpBottomBarClearance()) }
        }
    }

    @Test
    public fun settingsTestingCardLight() {
        screenshotRule.capture(name = "b3_settings_testing_light", theme = ThemeId.LIGHT) {
            HomeShell(initialTab = HomeTab.SETTINGS) { _, _ ->
                SettingsTestCardScreen(
                    state = AppUiState(screenMode = AppScreenMode.Home),
                    onEvent = {},
                    bottomInset = hpBottomBarClearance(),
                )
            }
        }
    }

    @Test
    public fun cannotOpenScreenLight() {
        screenshotRule.capture(name = "b3_cannot_open_light", theme = ThemeId.LIGHT) {
            CannotOpenScreen(problem = OpenProblem.Corrupt, onTryAgain = {})
        }
    }
}
