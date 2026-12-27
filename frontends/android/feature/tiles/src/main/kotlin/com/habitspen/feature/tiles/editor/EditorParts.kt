package com.habitspen.feature.tiles.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge

/**
 * A card with an icon, a title, a line under it and a switch; [expanded] shows below while it is on.
 */
// Reason: the card's words, its switch and what opens under it are one control.
@Suppress("LongParameterList")
@Composable
internal fun SwitchCard(
    icon: HpIconName,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    expanded: @Composable ColumnScope.() -> Unit = {},
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R24)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpInsideEdge()
            .padding(start = HpSpace.L, top = HpSpace.S, end = HpSpace.S, bottom = HpSpace.S),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        ) {
            HpIcon(icon = icon, size = 20.dp, tint = colors.ink)
            Column(modifier = Modifier.weight(1f)) {
                val line = HpType.INHERITED_LINE
                BasicText(
                    text = title,
                    style = HpType.body(
                        sizeSp = 16f,
                        weight = FontWeight.Bold,
                        color = colors.ink,
                        lineHeightMultiple = line,
                    ),
                )
                BasicText(
                    text = subtitle,
                    style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = line),
                )
            }
            HpSwitch(checked = checked, onCheckedChange = onCheckedChange, contentDescription = title)
        }
        if (checked) {
            Box(
                modifier = Modifier
                    .padding(end = HpSpace.S)
                    .padding(vertical = 7.5.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.line),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = HpSpace.XS, end = HpSpace.S, bottom = HpSpace.S),
                content = expanded,
            )
        }
    }
}

/** The colours of a [WideButton]. */
internal class WideButtonLook(val fill: Color, val ink: Color, val border: Color, val borderWidth: Dp)

/** A wide button with an icon, such as "Archive habit". */
// Reason: label, icon, colours and action are one button.
@Suppress("LongParameterList")
@Composable
internal fun WideButton(
    label: String,
    icon: HpIconName,
    look: WideButtonLook,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(HpRadii.R24)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = 0.97f)
            .background(color = look.fill, shape = shape)
            .border(width = look.borderWidth, color = look.border, shape = shape)
            .heightIn(min = 48.dp)
            .hpInsideEdge(look.borderWidth)
            .padding(horizontal = HpSpace.L, vertical = HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.CenterHorizontally),
    ) {
        HpIcon(icon = icon, size = 18.dp, tint = look.ink)
        BasicText(text = label, style = HpType.body(weight = FontWeight.Bold, color = look.ink))
    }
}

/** "Delete habit" or "Delete routine": words only, in the destructive colour. */
@Composable
internal fun DeleteButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .hpPress(onClick = onClick, pressedScale = 0.97f),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(weight = FontWeight.Bold, color = HpTheme.colors.destructive),
        )
    }
}

/** A thin line between the form and what archives or deletes. */
@Composable
internal fun EditorDivider(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().height(1.dp).background(HpTheme.colors.line))
}

/**
 * Draws [by] past each side of the form's margin, for a row that scrolls from edge to edge. The
 * content puts the margin back itself.
 */
internal fun Modifier.bleed(by: Dp): Modifier = layout { measurable, constraints ->
    val extra = by.roundToPx()
    val width = constraints.maxWidth + 2 * extra
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(width = constraints.maxWidth, height = placeable.height) { placeable.place(x = -extra, y = 0) }
}
