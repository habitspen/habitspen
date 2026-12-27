package com.habitspen.feature.tiles.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.weightLabel
import com.habitspen.feature.tiles.R

/** How much of the habit's colour the dark themes mix into the preview. */
private const val DARK_MIX_PERCENT = 16f
private const val PREVIEW_PERCENT = 0.6f

/** The live preview at the top of the editor: the Tile as Today will show it. */
@Composable
internal fun HabitPreview(draft: HabitDraft, icon: HpIconName, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val habit = HabitColors.forPalette(draft.color.palette, colors.isDark)
    val background = if (colors.isDark) {
        HabitColors.colorMix(foreground = habit.color, percent = DARK_MIX_PERCENT, background = colors.card)
    } else {
        habit.tint
    }
    val shape = RoundedCornerShape(HpRadii.R26)
    val name = draft.name.trimWhiteSpace()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = background, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpInsideEdge()
            .padding(HpSpace.L),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        Box(
            modifier = Modifier.size(52.dp).background(color = habit.color, shape = RoundedCornerShape(HpRadii.R18)),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(icon = icon, size = 26.dp, active = true, tint = colors.switchKnob, accent = colors.switchKnob)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = name.ifEmpty { stringResource(R.string.tiles_habit_new_title) },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(
                    sizeSp = 18f,
                    weight = FontWeight.Bold,
                    color = if (name.isEmpty()) colors.muted else colors.ink,
                    lineHeightMultiple = 1.2f,
                ).forName(name),
            )
            BasicText(
                text = stringResource(
                    R.string.tiles_preview_subtitle,
                    daysText(draft.days),
                    stringResource(R.string.tiles_importance_of, weightLabel(draft.importance)),
                ),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.muted,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ),
            )
        }
        Box(modifier = Modifier.clearAndSetSemantics {}) {
            PreviewControl(kind = draft.kind, color = habit.color)
        }
    }
}

@Composable
private fun PreviewControl(kind: HabitKind, color: Color) {
    val colors = HpTheme.colors
    when (kind) {
        HabitKind.CHECK -> Box(
            modifier = Modifier
                .size(40.dp)
                .background(color = colors.raised, shape = CircleShape)
                .border(width = 2.dp, color = color, shape = CircleShape),
        )

        HabitKind.PERCENT -> Column(horizontalAlignment = Alignment.End) {
            BasicText(
                text = stringResource(R.string.tiles_preview_percent),
                style = HpType.display(sizeSp = 20f, weight = FontWeight.SemiBold, color = colors.ink),
            )
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .width(64.dp)
                    .height(8.dp)
                    .background(color = colors.tint, shape = RoundedCornerShape(HpRadii.FULL)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(PREVIEW_PERCENT)
                        .fillMaxHeight()
                        .background(color = color, shape = RoundedCornerShape(HpRadii.FULL)),
                )
            }
        }

        HabitKind.AVOID -> Box(
            modifier = Modifier
                .height(32.dp)
                .background(color = color, shape = RoundedCornerShape(HpRadii.R16))
                .padding(horizontal = HpSpace.M),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = stringResource(R.string.tiles_preview_clean),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.switchKnob),
            )
        }
    }
}
