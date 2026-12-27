package com.habitspen.feature.settings.appearance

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.accentColorsFor
import com.habitspen.core.model.AccentId
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.isLargeText
import com.habitspen.feature.settings.page.settingsCard

/** The four accent colours in a row, or in two rows when the text is large. */
@Composable
internal fun AccentCard(selected: AccentId, onSelect: (AccentId) -> Unit, modifier: Modifier = Modifier) {
    val perRow = if (isLargeText()) 2 else AccentId.entries.size
    Column(
        modifier = modifier
            .fillMaxWidth()
            .settingsCard(HpTheme.colors)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (row in AccentId.entries.chunked(perRow)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                for (accent in row) {
                    AccentChoice(
                        accent = accent,
                        isPicked = accent == selected,
                        onPick = { onSelect(accent) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun AccentChoice(accent: AccentId, isPicked: Boolean, onPick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val haptics = HpTheme.haptics
    val spec = accentColorsFor(accent)
    val swatch = if (colors.isDark) spec.darkAccent else spec.lightAccent
    val name = stringResource(accent.label())
    val spoken = stringResource(R.string.settings_accent_spoken, name)
    val pick = {
        // The one already on is not chosen again.
        if (!isPicked) {
            haptics.tick(HapticTick.LIGHT)
            onPick()
        }
    }
    Column(
        modifier = modifier
            .hpPress(onClick = pick)
            .clearAndSetSemantics {
                contentDescription = spoken
                this.selected = isPicked
                onClick {
                    pick()
                    true
                }
            }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Swatch(color = swatch, isPicked = isPicked)
        BasicText(
            text = name,
            style = HpType.body(
                sizeSp = 14f,
                weight = if (isPicked) FontWeight.Bold else FontWeight.Medium,
                color = if (isPicked) colors.ink else colors.muted,
                lineHeightMultiple = 1.2f,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** The dot of one accent; the picked one has a ring round it and a check. */
@Composable
private fun Swatch(color: Color, isPicked: Boolean) {
    val knob = HpTheme.colors.switchKnob
    val ring = if (isPicked) Modifier.border(width = 2.dp, color = color, shape = CircleShape) else Modifier
    // 3 dp inside a ring of 2 dp, which is there but not seen while the colour isn't picked.
    Box(modifier = Modifier.size(46.dp).then(ring).padding(5.dp)) {
        Box(modifier = Modifier.fillMaxSize().background(color, CircleShape), contentAlignment = Alignment.Center) {
            if (isPicked) {
                HpIcon(
                    icon = HpUiIcons.CHECK,
                    size = 18.dp,
                    active = true,
                    tint = knob,
                    accent = knob,
                    strokeWidth = 2.4f,
                )
            }
        }
    }
}

private fun AccentId.label(): Int = when (this) {
    AccentId.ORANGE -> R.string.settings_accent_orange
    AccentId.BLUE -> R.string.settings_accent_blue
    AccentId.GREEN -> R.string.settings_accent_green
    AccentId.MAGENTA -> R.string.settings_accent_magenta
}
