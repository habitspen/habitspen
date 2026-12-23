package com.habitspen.feature.today.grid

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpBadge
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.R

private const val PRESSED = 0.92f
private const val STROKE = 2f

/** The round button on a Tile's corner in Edit layout: makes it wide, or compact again. */
@Composable
internal fun ResizeBadge(id: HabitId, name: String, wide: Boolean, onResize: (HabitId) -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(if (wide) R.string.today_make_compact_cd else R.string.today_make_wide_cd, name)
    Box(
        modifier = Modifier
            .semantics { contentDescription = spoken }
            .hpPress(onClick = { onResize(id) }, pressedScale = PRESSED, haptic = null),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(32.dp).hpBadge(colors), contentAlignment = Alignment.Center) {
            HpIcon(
                icon = if (wide) HpUiIcons.SHRINK else HpUiIcons.GROW,
                size = 16.dp,
                active = true,
                tint = colors.onSurfaceStrong,
                accent = colors.barAccent,
                strokeWidth = STROKE,
            )
        }
    }
}
