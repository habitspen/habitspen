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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.PaletteColor

private const val SWATCH_TOP_ROW_COUNT = 5
private val SWATCH_SIZE = 44.dp

/**
 * The name of [color] as the editors show and announce it (`hpPalette` in `hp_theme.dart`).
 */
@Composable
public fun paletteName(color: PaletteColor): String = stringResource(
    when (color) {
        PaletteColor.BLUE -> R.string.ds_color_blue
        PaletteColor.ORANGE -> R.string.ds_color_orange
        PaletteColor.AQUA -> R.string.ds_color_aqua
        PaletteColor.YELLOW -> R.string.ds_color_yellow
        PaletteColor.MAGENTA -> R.string.ds_color_magenta
        PaletteColor.GREEN -> R.string.ds_color_green
        PaletteColor.VIOLET -> R.string.ds_color_violet
        PaletteColor.RED -> R.string.ds_color_red
        PaletteColor.GRAY -> R.string.ds_color_gray
    },
)

/**
 * Nine-swatch habit colour picker arranged in 5 + 4 rows (`HpColorSwatches` in `hp_controls.dart`).
 */
@Composable
public fun HpColorSwatches(selected: PaletteColor, onSelect: (PaletteColor) -> Unit, modifier: Modifier = Modifier) {
    val all = PaletteColor.entries
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        SwatchRow(palettes = all.take(SWATCH_TOP_ROW_COUNT), selected = selected, onSelect = onSelect)
        SwatchRow(palettes = all.drop(SWATCH_TOP_ROW_COUNT), selected = selected, onSelect = onSelect)
    }
}

@Composable
private fun SwatchRow(palettes: List<PaletteColor>, selected: PaletteColor, onSelect: (PaletteColor) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.CenterHorizontally),
    ) {
        for (palette in palettes) {
            Swatch(palette = palette, isPicked = palette == selected, onSelect = onSelect)
        }
    }
}

@Composable
private fun Swatch(palette: PaletteColor, isPicked: Boolean, onSelect: (PaletteColor) -> Unit) {
    val colors = HpTheme.colors
    val tone = HabitColors.forPalette(palette = palette, isDark = colors.isDark).color
    val name = paletteName(palette)
    Box(
        modifier = Modifier
            .semantics {
                contentDescription = name
                this.selected = isPicked
                role = Role.RadioButton
            }
            .hpPress(
                onClick = { onSelect(palette) },
                pressedScale = 0.94f,
                role = Role.RadioButton,
            ),
        contentAlignment = Alignment.Center,
    ) {
        val ring = if (isPicked) {
            Modifier.border(width = 2.5.dp, color = tone, shape = CircleShape).padding(2.5.dp)
        } else {
            Modifier
        }
        Box(
            modifier = Modifier.size(SWATCH_SIZE).then(ring).background(color = tone, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (isPicked) {
                HpIcon(
                    icon = HpUiIcons.CHECK,
                    size = 18.dp,
                    active = true,
                    tint = colors.switchKnob,
                    accent = colors.switchKnob,
                    strokeWidth = 2.8f,
                )
            }
        }
    }
}
