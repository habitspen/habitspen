package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.PaletteColor

private const val SWATCH_TOP_ROW_COUNT = 5

/**
 * Nine-swatch habit colour picker arranged in 5 + 4 rows (`HpColorSwatches` in `hp_controls.dart`).
 */
@Composable
public fun HpColorSwatches(selected: PaletteColor, onSelect: (PaletteColor) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val all = PaletteColor.entries
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        SwatchRow(
            palettes = all.take(SWATCH_TOP_ROW_COUNT),
            selected = selected,
            isDark = colors.isDark,
            ringColor = colors.ink,
            onSelect = onSelect,
        )
        SwatchRow(
            palettes = all.drop(SWATCH_TOP_ROW_COUNT),
            selected = selected,
            isDark = colors.isDark,
            ringColor = colors.ink,
            onSelect = onSelect,
        )
    }
}

@Composable
private fun SwatchRow(
    palettes: List<PaletteColor>,
    selected: PaletteColor,
    isDark: Boolean,
    ringColor: Color,
    onSelect: (PaletteColor) -> Unit,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        for (palette in palettes) {
            val isPicked = palette == selected
            val fill = HabitColors.forPalette(palette = palette, isDark = isDark).color
            Box(
                modifier = Modifier
                    .semantics {
                        contentDescription = palette.wire
                        this.selected = isPicked
                        role = Role.RadioButton
                    }
                    .hpPress(onClick = { onSelect(palette) }, haptic = HapticTick.LIGHT, role = Role.RadioButton),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .then(
                            if (isPicked) {
                                Modifier
                                    .border(width = 2.dp, color = ringColor, shape = CircleShape)
                                    .padding(3.dp)
                            } else {
                                Modifier
                            },
                        )
                        .background(color = fill, shape = CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (isPicked) {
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
    }
}
