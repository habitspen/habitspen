package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.TonalPill

internal val ROW_CIRCLE = 40.dp

/** The round sign a device's or an event's row starts with. */
@Composable
internal fun RowSign(
    icon: HpIconName,
    fill: Color,
    tint: Color,
    modifier: Modifier = Modifier,
    isEdged: Boolean = true,
    size: Dp = 19.dp,
) {
    val edge = if (isEdged) Modifier.border(1.dp, HpTheme.colors.hairBorder, CircleShape) else Modifier
    Box(
        modifier = modifier.size(ROW_CIRCLE).background(color = fill, shape = CircleShape).then(edge),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = icon, size = size, tint = tint, strokeWidth = 2f)
    }
}

/** A hairline between two rows of a card. */
@Composable
internal fun RowLine(inset: Dp, modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(horizontal = inset).height(1.dp).background(HpTheme.colors.line))
}

/** Grey rows where the list will be, while the server is asked. */
@Composable
internal fun PlaceholderRows(count: Int, modifier: Modifier = Modifier) {
    val grey = HpTheme.colors.line
    Column(modifier = modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(count) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(ROW_CIRCLE).background(grey, CircleShape))
                Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.width(170.dp).height(14.dp).background(grey, RoundedCornerShape(7.dp)))
                    Box(Modifier.width(110.dp).height(12.dp).background(grey, RoundedCornerShape(6.dp)))
                }
            }
        }
    }
}

/** Why the list couldn't be shown, with **Try again**. [offline] is said when there is no connection. */
@Composable
internal fun FetchFailed(
    problem: Fetched.Failed,
    offline: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isBusy: Boolean = false,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HpIcon(icon = HpUiIcons.OFFLINE, size = 20.dp, tint = colors.destructive)
        BasicText(
            text = if (problem.isOffline) offline else problem.message,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = colors.destructive,
                lineHeightMultiple = 1.4f,
            ),
            modifier = Modifier.weight(1f),
        )
        TonalPill(label = stringResource(R.string.settings_try_again), onClick = onRetry, enabled = !isBusy)
    }
}
