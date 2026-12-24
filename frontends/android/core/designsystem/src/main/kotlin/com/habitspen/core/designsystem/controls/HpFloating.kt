package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpShadow
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.ThemeId

private val glassBadge = Color(0xF724242E)
private val glassBadgeEdge = Color(0x5CFFFFFF)
private val blackBadgeEdge = Color(0x40FFFFFF)
private val glassBadgeShadow =
    HpShadow(color = Color(0x99000000), blur = 10.dp, spread = (-2).dp, offsetX = 0.dp, offsetY = 3.dp)

/** A small round button over a Tile's corner (`_ResizeBadge`): solid, so it reads on any colour. */
public fun Modifier.hpBadge(colors: HpColors): Modifier = this
    .hpShadows(if (colors.isGlass) listOf(glassBadgeShadow) else colors.raisedShadows, CircleShape)
    .background(color = if (colors.isGlass) glassBadge else colors.raised, shape = CircleShape)
    .border(
        width = 1.dp,
        color = when (colors.id) {
            ThemeId.GLASS -> glassBadgeEdge
            ThemeId.BLACK -> blackBadgeEdge
            ThemeId.LIGHT, ThemeId.DARK -> colors.raisedBorder
        },
        shape = CircleShape,
    )
    .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = HpRadii.FULL)

/** The shadow of a Tile lifted by the finger. */
public fun Modifier.hpLifted(colors: HpColors, cornerRadius: Dp): Modifier = hpShadows(
    shadows = listOf(
        HpShadow(
            color = Color.Black.copy(alpha = if (colors.isDark) 0.55f else 0.22f),
            blur = 24.dp,
            spread = (-4).dp,
            offsetX = 0.dp,
            offsetY = 12.dp,
        ),
    ),
    shape = RoundedCornerShape(cornerRadius),
)

private val floatingShadows = mapOf(
    ThemeId.LIGHT to Color(0x2E000000),
    ThemeId.DARK to Color(0x99000000),
    ThemeId.GLASS to Color(0x80000000),
)

/** The ground of the round Create button and of Edit layout's Done, both floating over the page. */
public fun Modifier.hpFloating(colors: HpColors): Modifier {
    val shadow = floatingShadows[colors.id]?.let {
        HpShadow(color = it, blur = 18.dp, spread = (-4).dp, offsetX = 0.dp, offsetY = 6.dp)
    }
    val ground = when (colors.id) {
        ThemeId.LIGHT, ThemeId.DARK -> colors.raised
        ThemeId.BLACK -> colors.surface
        ThemeId.GLASS -> colors.sheetBackground
    }
    val edge = if (colors.id == ThemeId.BLACK) colors.hairBorder else colors.raisedBorder
    return this
        .hpShadows(listOfNotNull(shadow), CircleShape)
        .background(color = ground, shape = CircleShape)
        .border(width = 1.dp, color = edge, shape = CircleShape)
        .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = HpRadii.FULL)
}

private val penShadows = mapOf(
    ThemeId.LIGHT to Color(0x2E000000),
    ThemeId.DARK to Color(0x80000000),
    ThemeId.GLASS to Color(0x66000000),
)

/** The ground of the Journal's two floating buttons: the pen and the one that jumps (`_JournalPenFab`). */
public fun Modifier.hpFloatingPen(colors: HpColors): Modifier {
    val shadow = penShadows[colors.id]?.let {
        HpShadow(color = it, blur = 20.dp, spread = (-4).dp, offsetX = 0.dp, offsetY = 8.dp)
    }
    val ground = when (colors.id) {
        ThemeId.LIGHT, ThemeId.DARK -> colors.raised
        ThemeId.BLACK -> colors.background
        ThemeId.GLASS -> colors.sheetBackground
    }
    val edge = if (colors.id == ThemeId.BLACK) colors.hairBorder else colors.raisedBorder
    return this
        .hpShadows(listOfNotNull(shadow), CircleShape)
        .background(color = ground, shape = CircleShape)
        .border(width = 1.dp, color = edge, shape = CircleShape)
        .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = HpRadii.FULL)
}

/** The Create button while its menu is open: the accent colour, glowing. */
public fun Modifier.hpFloatingOpen(colors: HpColors): Modifier = this
    .hpShadows(
        shadows = listOf(
            HpShadow(
                color = colors.accent.copy(alpha = 0.32f),
                blur = 20.dp,
                spread = (-4).dp,
                offsetX = 0.dp,
                offsetY = 8.dp,
            ),
        ),
        shape = CircleShape,
    )
    .background(color = colors.accent, shape = CircleShape)

/** The ground of the Create menu. */
public fun Modifier.hpFloatingMenu(colors: HpColors): Modifier {
    val radius = 26.dp
    val shape = RoundedCornerShape(radius)
    val ground = when (colors.id) {
        ThemeId.LIGHT -> colors.raised
        ThemeId.DARK, ThemeId.BLACK -> colors.card
        ThemeId.GLASS -> colors.sheetBackground
    }
    val shadow = HpShadow(
        color = Color.Black.copy(alpha = if (colors.isDark) 0.65f else 0.20f),
        blur = 24.dp,
        spread = (-6).dp,
        offsetX = 0.dp,
        offsetY = 10.dp,
    )
    return this
        .hpShadows(listOf(shadow), shape)
        .background(color = ground, shape = shape)
        .border(width = 1.dp, color = if (colors.isDark) colors.raisedBorder else colors.hairBorder, shape = shape)
        .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = radius)
}
