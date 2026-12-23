package com.habitspen.app

import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.notyet.NotYetTabScreen
import com.habitspen.app.notyet.SettingsTestCardScreen
import com.habitspen.app.shell.HomeShell
import com.habitspen.app.shell.HomeTab
import com.habitspen.app.shell.HpBottomBarTotalClearance
import com.habitspen.app.trial.TrialContent
import com.habitspen.app.trial.TrialHabitRow
import com.habitspen.app.trial.TrialUiState
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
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
        val sampleTrial = TrialUiState(
            dateLabel = "Wednesday, December 23",
            score = 75.0,
            due = 4,
            complete = 3,
            perfectStreak = 2,
            habits = listOf(
                TrialHabitRow(
                    id = HabitId("h-1"),
                    name = "Morning run",
                    kind = HabitKind.CHECK,
                    value = 100,
                    streak = 5,
                ),
                TrialHabitRow(
                    id = HabitId("h-2"),
                    name = "Read 20 pages",
                    kind = HabitKind.CHECK,
                    value = null,
                    streak = 2,
                ),
            ),
        )
        screenshotRule.captureMatrix(baseName = "b3_home_shell") {
            HomeShell { tab, _ ->
                when (tab) {
                    HomeTab.TODAY -> TrialContent(
                        state = sampleTrial,
                        onEvent = {},
                        bottomInset = HpBottomBarTotalClearance,
                    )

                    HomeTab.TILES, HomeTab.JOURNAL, HomeTab.STATS, HomeTab.SETTINGS ->
                        NotYetTabScreen(title = tab.name, bottomInset = HpBottomBarTotalClearance)
                }
            }
        }
    }

    @Test
    public fun settingsTestingCardLight() {
        screenshotRule.capture(name = "b3_settings_testing_light", theme = ThemeId.LIGHT) {
            HomeShell(initialTab = HomeTab.SETTINGS) { _, _ ->
                SettingsTestCardScreen(
                    state = AppUiState(screenMode = AppScreenMode.Home),
                    onEvent = {},
                    bottomInset = HpBottomBarTotalClearance,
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
