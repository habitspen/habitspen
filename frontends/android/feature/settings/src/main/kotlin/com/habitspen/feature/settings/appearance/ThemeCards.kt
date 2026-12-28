package com.habitspen.feature.settings.appearance

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpThemePreview
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId
import com.habitspen.feature.settings.R

private val CARD_CORNER = 20.dp
private const val CHANGE_MS = 200

/** The four themes, two by two at every text size, each a small picture of itself. */
@Composable
internal fun ThemeCards(
    selected: ThemeId,
    accent: AccentId,
    onSelect: (ThemeId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (pair in ThemeId.entries.chunked(2)) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (theme in pair) {
                    ThemeCard(
                        theme = theme,
                        accent = accent,
                        isPicked = theme == selected,
                        onPick = { onSelect(theme) },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ThemeCard(
    theme: ThemeId,
    accent: AccentId,
    isPicked: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val name = stringResource(theme.label())
    val line = stringResource(theme.line())
    val spoken = stringResource(R.string.settings_theme_spoken, name, line)
    val edge by animateColorAsState(
        targetValue = if (isPicked) colors.accent else colors.hairBorder,
        animationSpec = HpTheme.motion.fade(durationMs = CHANGE_MS),
        label = "ThemeCardEdge",
    )
    val shape = RoundedCornerShape(CARD_CORNER)
    Column(
        modifier = modifier
            .hpPress(onClick = onPick, pressedScale = 0.97f)
            .clearAndSetSemantics {
                contentDescription = spoken
                this.selected = isPicked
                onClick {
                    onPick()
                    true
                }
            }
            .hpTopHighlight(colors.hairTopHighlight, CARD_CORNER)
            .background(color = colors.card, shape = shape)
            .border(width = if (isPicked) 2.dp else 1.dp, color = edge, shape = shape)
            // The edge and the padding make 11 dp together, so nothing inside moves when picked.
            .padding(11.dp),
    ) {
        HpThemePreview(theme = theme, accent = accent)
        BasicText(
            text = name,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink, lineHeightMultiple = 1.2f),
            modifier = Modifier.padding(top = 10.dp),
        )
        BasicText(
            text = line,
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.25f),
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

private fun ThemeId.label(): Int = when (this) {
    ThemeId.LIGHT -> R.string.settings_theme_light
    ThemeId.DARK -> R.string.settings_theme_dark
    ThemeId.BLACK -> R.string.settings_theme_black
    ThemeId.GLASS -> R.string.settings_theme_glass
}

private fun ThemeId.line(): Int = when (this) {
    ThemeId.LIGHT -> R.string.settings_theme_light_line
    ThemeId.DARK -> R.string.settings_theme_dark_line
    ThemeId.BLACK -> R.string.settings_theme_black_line
    ThemeId.GLASS -> R.string.settings_theme_glass_line
}
