package com.habitspen.app.theme

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SH-07. Verifies theme and accent cross-dissolve timing for Full (360 ms), Fades (120 ms), and
 * None (0 ms) (`stage-b.md §6.1 & §9`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ThemeChangeTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun fullMotionCrossDissolvesOver360Ms() {
        var theme by mutableStateOf(ThemeId.LIGHT)
        var dissolving = false
        composeRule.setContent {
            HpTheme(theme = theme, motion = HpMotion(MotionLevel.FULL)) {
                ThemeCrossDissolve(
                    theme = theme,
                    accent = AccentId.ORANGE,
                    onDissolveActiveChange = { dissolving = it },
                ) { activeTheme, _ ->
                    BasicText(text = "Theme ${activeTheme.wire}")
                }
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Theme light").assertIsDisplayed()

        composeRule.mainClock.autoAdvance = false
        theme = ThemeId.DARK
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(180L)
        assertTrue("dissolve active mid-way at 180 ms", dissolving)

        composeRule.mainClock.advanceTimeBy(260L)
        assertFalse("dissolve finished after 360 ms", dissolving)
        composeRule.onNodeWithText("Theme dark").assertIsDisplayed()
    }

    @Test
    public fun fadesMotionCrossDissolvesOver120Ms() {
        var accent by mutableStateOf(AccentId.ORANGE)
        var dissolving = false
        composeRule.setContent {
            HpTheme(accent = accent, motion = HpMotion(MotionLevel.FADES)) {
                ThemeCrossDissolve(
                    theme = ThemeId.LIGHT,
                    accent = accent,
                    onDissolveActiveChange = { dissolving = it },
                ) { _, activeAccent ->
                    BasicText(text = "Accent ${activeAccent.wire}")
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        accent = AccentId.BLUE
        Snapshot.sendApplyNotifications()
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeBy(60L)
        assertTrue("dissolve active at 60 ms", dissolving)

        composeRule.mainClock.advanceTimeBy(120L)
        assertFalse("dissolve finished after 120 ms", dissolving)
        composeRule.onNodeWithText("Accent blue").assertIsDisplayed()
    }

    @Test
    public fun noneMotionSwitchesAtOnce() {
        var theme by mutableStateOf(ThemeId.LIGHT)
        var everDissolved = false
        composeRule.setContent {
            HpTheme(theme = theme, motion = HpMotion(MotionLevel.NONE)) {
                ThemeCrossDissolve(
                    theme = theme,
                    accent = AccentId.ORANGE,
                    onDissolveActiveChange = { if (it) everDissolved = true },
                ) { activeTheme, _ ->
                    BasicText(text = "Theme ${activeTheme.wire}")
                }
            }
        }
        composeRule.waitForIdle()

        theme = ThemeId.BLACK
        composeRule.waitForIdle()
        assertFalse(everDissolved)
        composeRule.onNodeWithText("Theme black").assertIsDisplayed()
    }
}
