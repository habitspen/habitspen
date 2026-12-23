package com.habitspen.app.notyet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.app.AppEvent
import com.habitspen.app.AppUiState
import com.habitspen.app.R
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.accentColorsFor
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId

/**
 * Placeholder tab for screens arriving in a later stage (`stage-b.md §7.1`).
 * Emptied in Stages B5, C, and E; Stage F refuses builds that still keep `notyet`.
 */
@Composable
internal fun NotYetTabScreen(title: String, bottomInset: Dp, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier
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
            style = HpType.body().copy(color = colors.muted),
        )
    }
}

/**
 * Settings placeholder hosting the temporary "For testing" card (choice C21, `stage-b.md §7.1`).
 * Writes the real `meta` keys Stage C's full Settings pages will use.
 */
@Composable
internal fun SettingsTestCardScreen(
    state: AppUiState,
    onEvent: (AppEvent) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(
                start = HpSpace.TAB_PADDING,
                end = HpSpace.TAB_PADDING,
                top = HpSpace.TAB_TOP_PADDING,
                bottom = bottomInset + HpSpace.XL,
            ),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpTabHeader(title = { HpPageTitle(title = stringResource(R.string.app_tab_settings)) })
        SettingsTestingCard(state = state, onEvent = onEvent)
    }
}

@Composable
private fun SettingsTestingCard(state: AppUiState, onEvent: (AppEvent) -> Unit) {
    val colors = HpTheme.colors
    val cardShape = RoundedCornerShape(HpRadii.R24)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = colors.card, shape = cardShape)
            .border(width = 1.dp, color = colors.line, shape = cardShape)
            .padding(HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        BasicText(
            text = stringResource(R.string.app_testing_card_title),
            style = HpType.heading(sizeSp = 20f).copy(color = colors.ink),
        )
        ThemePickerRow(
            selected = state.theme,
            onSelect = { onEvent(AppEvent.SetTheme(it)) },
        )
        AccentPickerRow(
            selected = state.accent,
            isDark = colors.isDark,
            onSelect = { onEvent(AppEvent.SetAccent(it)) },
        )
        ToggleSettingRow(
            label = stringResource(R.string.app_testing_reduce_motion),
            checked = state.reduceMotion,
            onCheckedChange = { onEvent(AppEvent.SetReduceMotion(it)) },
        )
        ToggleSettingRow(
            label = stringResource(R.string.app_testing_celebrations),
            checked = state.celebrations,
            onCheckedChange = { onEvent(AppEvent.SetCelebrations(it)) },
        )
        ToggleSettingRow(
            label = stringResource(R.string.app_testing_haptics),
            checked = state.haptics,
            onCheckedChange = { onEvent(AppEvent.SetHaptics(it)) },
        )
        if (!state.hasHabits) {
            HpPillButton(
                label = stringResource(R.string.app_testing_load_sample),
                onClick = { onEvent(AppEvent.ShowNotYetToast) },
                primary = false,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ThemePickerRow(selected: ThemeId, onSelect: (ThemeId) -> Unit) {
    val colors = HpTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        BasicText(text = stringResource(R.string.app_testing_theme), style = HpType.label().copy(color = colors.ink))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
            for (theme in ThemeId.entries) {
                val picked = theme == selected
                val shape = RoundedCornerShape(HpRadii.R14)
                val bg = if (picked) {
                    Modifier
                        .background(color = colors.tint, shape = shape)
                        .border(width = 1.5.dp, color = colors.accent, shape = shape)
                } else {
                    Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.R14)
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .semantics {
                            this.selected = picked
                            role = Role.RadioButton
                        }
                        .hpPress(onClick = { onSelect(theme) }, haptic = HapticTick.LIGHT, role = Role.RadioButton)
                        .then(bg)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = stringResource(themeLabelRes(theme)),
                        style = HpType.caption().copy(color = if (picked) colors.accentText else colors.muted),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentPickerRow(selected: AccentId, isDark: Boolean, onSelect: (AccentId) -> Unit) {
    val colors = HpTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        BasicText(text = stringResource(R.string.app_testing_accent), style = HpType.label().copy(color = colors.ink))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HpSpace.M)) {
            for (accent in AccentId.entries) {
                AccentSwatch(
                    accent = accent,
                    picked = accent == selected,
                    isDark = isDark,
                    onClick = { onSelect(accent) },
                )
            }
        }
    }
}

@Composable
private fun AccentSwatch(accent: AccentId, picked: Boolean, isDark: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val spec = accentColorsFor(accent)
    val dotColor = if (isDark) spec.darkAccent else spec.lightAccent
    val label = stringResource(accentLabelRes(accent))
    val ring = if (picked) {
        Modifier
            .border(width = 2.dp, color = colors.ink, shape = CircleShape)
            .padding(3.dp)
    } else {
        Modifier
    }
    Box(
        modifier = Modifier
            .semantics {
                contentDescription = label
                this.selected = picked
                role = Role.RadioButton
            }
            .hpPress(onClick = onClick, haptic = HapticTick.LIGHT, role = Role.RadioButton),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(ring)
                .background(color = dotColor, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (picked) {
                HpIcon(
                    icon = HpUiIcons.CHECK,
                    size = 16.dp,
                    active = true,
                    tint = HpColors.PureWhite,
                    accent = HpColors.PureWhite,
                    strokeWidth = 2.4f,
                )
            }
        }
    }
}

@Composable
private fun ToggleSettingRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            style = HpType.body().copy(color = colors.ink),
            modifier = Modifier.weight(1f),
        )
        HpSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = label)
    }
}

private fun themeLabelRes(theme: ThemeId): Int = when (theme) {
    ThemeId.LIGHT -> R.string.app_testing_theme_light
    ThemeId.DARK -> R.string.app_testing_theme_dark
    ThemeId.BLACK -> R.string.app_testing_theme_black
    ThemeId.GLASS -> R.string.app_testing_theme_glass
}

private fun accentLabelRes(accent: AccentId): Int = when (accent) {
    AccentId.ORANGE -> R.string.app_testing_accent_orange
    AccentId.BLUE -> R.string.app_testing_accent_blue
    AccentId.GREEN -> R.string.app_testing_accent_green
    AccentId.MAGENTA -> R.string.app_testing_accent_magenta
}
