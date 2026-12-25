package com.habitspen.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.shell.HomeShell
import com.habitspen.app.shell.HomeTab
import com.habitspen.app.shell.hpBottomBarClearance
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.ThemeId
import com.habitspen.core.security.AppLock
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testingandroid.FakeAuthenticator
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.navigation.NotificationsLinks
import com.habitspen.feature.settings.navigation.SettingsLinks
import com.habitspen.feature.settings.navigation.SettingsTab
import com.habitspen.feature.settings.navigation.settingsViewModelFactory
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for the `:app` shell, the Settings tab inside it, and `CannotOpenScreen`
 * across all four themes and 2× text (`stage-b.md §8`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AppShellScreenshotTest {

    @get:Rule
    public val screenshotRule: ScreenshotRule = ScreenshotRule()

    // Unopened: the tab's one word from the store, **Locked**, stays away.
    private val temp = TempHabitStore.create(clock = MutableClock(), dispatcher = UnconfinedTestDispatcher())
    private val settings = settingsViewModelFactory(temp.store, AppLock(temp.store, FakeAuthenticator()))

    @After
    public fun close() {
        temp.close()
    }

    @Test
    public fun homeShellAcrossAllThemesAndLargeText() {
        screenshotRule.captureMatrix(baseName = "b3_home_shell") {
            HomeShell { tab, _ -> PlaceholderTab(title = tab.name, bottomInset = hpBottomBarClearance()) }
        }
    }

    @Test
    public fun settingsTabAboveTheBarLight() {
        screenshotRule.capture(name = "c6_shell_settings_light", theme = ThemeId.LIGHT) {
            HomeShell(initialTab = HomeTab.SETTINGS) { _, _ ->
                SettingsTab(
                    factory = settings,
                    links = SettingsLinks(
                        onOpen = {},
                        onNotYet = {},
                        onToast = {},
                        notifications = NotificationsLinks({}, {}, {}),
                    ),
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

/** A plain tab, so that the pictures show the shell and no screen's content. */
@Composable
private fun PlaceholderTab(title: String, bottomInset: Dp) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = HpSpace.TAB_PADDING,
                end = HpSpace.TAB_PADDING,
                top = HpSpace.TAB_TOP_PADDING,
                bottom = bottomInset,
            ),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpTabHeader(title = { HpPageTitle(title = title) })
        BasicText(
            text = stringResource(R.string.app_not_yet_body),
            style = HpType.body().copy(color = HpTheme.colors.muted),
        )
    }
}
