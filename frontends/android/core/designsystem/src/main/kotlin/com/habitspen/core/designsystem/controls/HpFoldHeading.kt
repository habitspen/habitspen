package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val FOLD_TURN_MS = 240
private const val OPEN_DEGREES = 90f
private const val CHEVRON_STROKE = 2.2f
private val LETTER_SPACING = 0.2.sp

/**
 * A Group's heading (`HpFoldHeading` in `group_ui.dart`): its name, and a chevron that turns down
 * once open. [onEdit] adds the pencil Group mode shows.
 */
@Composable
public fun HpFoldHeading(
    title: String,
    folded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (() -> Unit)? = null,
) {
    val colors = HpTheme.colors
    val stateLabel = stringResource(if (folded) R.string.ds_folded else R.string.ds_expanded)
    val turn = animateFloatAsState(
        targetValue = if (folded) 0f else OPEN_DEGREES,
        animationSpec = HpTheme.motion.motionTween(durationMs = FOLD_TURN_MS),
        label = "HpFoldChevron",
    )
    Row(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .semantics { stateDescription = stateLabel }
                .hpPress(onClick = onToggle, pressedScale = 0.98f, haptic = HapticTick.LIGHT)
                .defaultMinSize(minHeight = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BasicText(
                text = title,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.muted)
                    .copy(letterSpacing = LETTER_SPACING),
            )
            HpIcon(
                icon = HpUiIcons.CR,
                modifier = Modifier.graphicsLayer { rotationZ = turn.value },
                size = 16.dp,
                tint = colors.muted,
                strokeWidth = CHEVRON_STROKE,
            )
        }
        if (onEdit != null) {
            HpCircleButton(
                icon = HpHabitIcons.PENCIL,
                contentDescription = stringResource(R.string.ds_edit_group, title),
                onClick = onEdit,
                diameter = 40.dp,
                iconSize = 17.dp,
                raised = true,
            )
        }
    }
}
