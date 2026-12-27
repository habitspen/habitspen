package com.habitspen.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpTopHighlight

private val CORNERS = 24.dp
private val BADGE = 44.dp
private val BADGE_CORNERS = 14.dp
private const val BADGE_ALPHA = 0.14f

/** The server wants a newer app (`HpUpdateRequiredCard`): it says so, and can't be put away. */
@Composable
internal fun UpdateRequiredCard(modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CORNERS)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = if (colors.isGlass) colors.hairBorder else colors.line, shape = shape)
            .hpTopHighlight(colors.hairTopHighlight, CORNERS)
            .hpInsideEdge()
            .padding(16.dp)
            // Read as one.
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(BADGE)
                .background(color = colors.accent.copy(alpha = BADGE_ALPHA), shape = RoundedCornerShape(BADGE_CORNERS)),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(HpUiIcons.INFO, size = 22.dp, tint = colors.accent)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            BasicText(
                text = stringResource(R.string.today_update_title),
                style = HpType.display(sizeSp = 17f, weight = FontWeight.SemiBold, color = colors.ink),
            )
            BasicText(
                text = stringResource(R.string.today_update_body),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = colors.muted,
                    lineHeightMultiple = 1.35f,
                ),
            )
        }
    }
}
