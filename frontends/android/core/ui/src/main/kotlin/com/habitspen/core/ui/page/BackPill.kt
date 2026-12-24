package com.habitspen.core.ui.page

import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSurfaceButton
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

/**
 * The way back from a page that lies over the tabs: **‹** and where it leads.
 *
 * @param spoken what a screen reader says, *"Back to stats"*.
 */
@Composable
public fun BackPill(label: String, spoken: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val ink = HpTheme.colors.onSurfaceStrong
    HpSurfaceButton(onClick = onClick, modifier = modifier.semantics { contentDescription = spoken }) {
        HpIcon(icon = HpUiIcons.CL, size = 20.dp, tint = ink)
        BasicText(text = label, maxLines = 1, style = HpType.label().copy(color = ink))
    }
}
