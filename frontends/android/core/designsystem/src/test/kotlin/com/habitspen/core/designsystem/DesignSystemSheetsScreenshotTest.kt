package com.habitspen.core.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpDaysPicker
import com.habitspen.core.designsystem.controls.HpFoldHeading
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpScoreRing
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.controls.HpTickCircle
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.controls.HpWeightBars
import com.habitspen.core.designsystem.icons.HpBrandMark
import com.habitspen.core.designsystem.icons.HpCrownIcon
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.Importance
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.ThemeId
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot sheets for `:core:designsystem` controls and icons across all four themes and 2× text
 * (`stage-b.md §8`).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class DesignSystemSheetsScreenshotTest {

    @get:Rule
    public val screenshotRule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun controlsSheetAcrossAllThemesAndLargeText() {
        screenshotRule.captureMatrix(baseName = "b2_controls") {
            ControlsSheet()
        }
    }

    @Test
    public fun iconsSheetLight() {
        screenshotRule.capture(name = "b2_icons_light", theme = ThemeId.LIGHT) { IconsSheet() }
    }

    @Test
    public fun iconsSheetDark() {
        screenshotRule.capture(name = "b2_icons_dark", theme = ThemeId.DARK) { IconsSheet() }
    }

    @Test
    public fun iconsSheetBlack() {
        screenshotRule.capture(name = "b2_icons_black", theme = ThemeId.BLACK) { IconsSheet() }
    }

    @Test
    public fun iconsSheetGlass() {
        screenshotRule.capture(name = "b2_icons_glass", theme = ThemeId.GLASS) { IconsSheet() }
    }
}

@Composable
private fun ControlsSheet() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = HpSpace.TAB_PADDING, vertical = HpSpace.S),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HpPageTitle(title = "Controls", fontSizeSp = 28f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                HpScoreRing(score = 75.0, spoken = "Daily score 75 percent")
                HpTickCircle(done = true, onToggle = {})
                HpTickCircle(done = false, onToggle = {}, diameter = 32.dp)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HpPillButton(label = "Save", onClick = {}, primary = true)
            HpPillButton(label = "Cancel", onClick = {}, primary = false)
            HpSwitch(checked = true, onCheckedChange = {})
            HpCircleButton(icon = HpUiIcons.PLUS, contentDescription = "Add", onClick = {}, raised = true)
        }
        HpSegmented(options = listOf("Habits", "Routines"), selectedIndex = 0, onSelect = {})
        HpWeightBars(importance = Importance.MEDIUM, onSelect = {})
        HpDaysPicker(mask = WeekdayMask.WEEKDAYS, onChange = {})
        HpTimeStepper(minutesOfDay = 8 * 60 + 30, onChange = {}, is24HourOverride = false)
        HpColorSwatches(selected = PaletteColor.ORANGE, onSelect = {})
        HpNameInput(
            value = "Morning walk",
            onValueChange = {},
            softMax = 60,
            hardMax = 100,
            placeholder = "Habit name",
        )
        HpFoldHeading(title = "Completed", folded = false, onToggle = {}, onEdit = {})
    }
}

@Composable
private fun IconsSheet() {
    val colors = HpTheme.colors
    val featured = listOf(
        HpUiIcons.TODAY,
        HpUiIcons.TILES,
        HpHabitIcons.JOURNAL,
        HpUiIcons.STATS,
        HpUiIcons.SETTINGS,
        HpHabitIcons.HEART,
        HpHabitIcons.WATER,
        HpHabitIcons.RUN,
        HpHabitIcons.BOOK,
        HpHabitIcons.CALM,
        HpHabitIcons.SHIELD,
        HpHabitIcons.SUNRISE,
        HpHabitIcons.SUN,
        HpHabitIcons.MOON,
        HpUiIcons.CLOCK,
        HpHabitIcons.FLAME,
        HpHabitIcons.DUMBBELL,
        HpHabitIcons.COFFEE,
        HpHabitIcons.WALLET,
        HpHabitIcons.MUSIC,
        HpHabitIcons.LEAF,
        HpUiIcons.LAYOUT,
        HpUiIcons.CHECK,
        HpHabitIcons.TRASH,
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = HpSpace.TAB_PADDING, vertical = HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HpPageTitle(title = "Icons", fontSizeSp = 28f)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            ) {
                HpCrownIcon(size = 18.dp)
                HpBrandMark(size = 44.dp)
            }
        }
        IconSampleGrid(icons = featured, active = false, tint = colors.muted)
        IconSampleGrid(icons = featured, active = true, tint = colors.ink)
    }
}

@Composable
private fun IconSampleGrid(icons: List<HpIconName>, active: Boolean, tint: androidx.compose.ui.graphics.Color) {
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        for (row in icons.chunked(6)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                for (icon in row) {
                    HpIcon(icon = icon, size = 24.dp, active = active, tint = tint)
                }
            }
        }
    }
}
