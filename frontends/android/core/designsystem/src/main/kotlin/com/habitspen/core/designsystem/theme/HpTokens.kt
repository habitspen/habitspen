package com.habitspen.core.designsystem.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Spacing scale on a 4 dp grid (`HpSpace` and tab/bar metrics in `hp_theme.dart`, stage-b.md §3).
 */
public object HpSpace {
    /** 4 dp — gaps inside compact controls. */
    public val XS: Dp = 4.dp

    /** 8 dp — small spacing between related items. */
    public val S: Dp = 8.dp

    /** 12 dp — gap between a label and its control. */
    public val M: Dp = 12.dp

    /** 16 dp — gap between cards. */
    public val L: Dp = 16.dp

    /** 24 dp — gap between sections of a form or page. */
    public val XL: Dp = 24.dp

    /** 32 dp — generous section end spacing. */
    public val XXL: Dp = 32.dp

    /** 20 dp — horizontal padding of sheets and editors. */
    public val PAGE_PADDING: Dp = 20.dp

    /** 18 dp — horizontal padding of tab content (Today, Tiles, Stats, Settings). */
    public val TAB_PADDING: Dp = 18.dp

    /** 30 dp — space between the status bar and each tab's title row. */
    public val TAB_TOP_PADDING: Dp = 30.dp

    /** 56 dp — minimum height of each tab's title row. */
    public val TAB_TITLE_ROW_HEIGHT: Dp = 56.dp

    /** 68 dp — height of the floating bottom bar. */
    public val BOTTOM_BAR_HEIGHT: Dp = 68.dp

    /** 12 dp — horizontal and bottom inset of the floating bottom bar. */
    public val BOTTOM_BAR_INSET: Dp = 12.dp

    /** 440 dp — maximum width of the floating bottom bar on wide screens. */
    public val BOTTOM_BAR_MAX_WIDTH: Dp = 440.dp
}

/**
 * Corner radii used across Habits Pen controls and surfaces (stage-b.md §3).
 */
public object HpRadii {
    /** 14 dp — compact icons, badges, inputs. */
    public val R14: Dp = 14.dp

    /** 16 dp — icon picker cells. */
    public val R16: Dp = 16.dp

    /** 17 dp — segmented controls and pills. */
    public val R17: Dp = 17.dp

    /** 18 dp — secondary buttons and habit icon tiles. */
    public val R18: Dp = 18.dp

    /** 20 dp — standard buttons and compact cards. */
    public val R20: Dp = 20.dp

    /** 22 dp — habit tiles and list cards. */
    public val R22: Dp = 22.dp

    /** 24 dp — primary cards, banners, confirm dialogs. */
    public val R24: Dp = 24.dp

    /** 26 dp — floating bottom navigation bar. */
    public val R26: Dp = 26.dp

    /** 28 dp — bottom sheets. */
    public val R28: Dp = 28.dp

    /** Full pill corner radius. */
    public val FULL: Dp = 999.dp

    /** Rounded shape helper for [radius]. */
    public fun shape(radius: Dp): RoundedCornerShape = RoundedCornerShape(radius)
}

/**
 * Named shadows matching Flutter's `hp_controls.dart` inline shadows (Black uses none).
 */
public object HpShadows {
    /** Soft shadow on the white switch knob. */
    public val SwitchKnob: List<HpShadow> = listOf(
        HpShadow(color = Color(0x4D000000), blur = 6.dp, spread = (-1).dp, offsetX = 0.dp, offsetY = 2.dp),
    )

    /** Top edge shadow on Light bottom sheets. */
    public val LightSheet: List<HpShadow> = listOf(
        HpShadow(color = Color(0x1C000000), blur = 10.dp, spread = 0.dp, offsetX = 0.dp, offsetY = (-2).dp),
    )

    /** Soft elevation shadow on Light confirm cards. */
    public val LightConfirmCard: List<HpShadow> = listOf(
        HpShadow(color = Color(0x24000000), blur = 12.dp, spread = 0.dp, offsetX = 0.dp, offsetY = 4.dp),
    )
}

/** Applies a list of [HpShadow]s via `Modifier.dropShadow` without clipping content (no-op on Black). */
public fun Modifier.hpShadows(shadows: List<HpShadow>, shape: Shape): Modifier = shadows.fold(this) { acc, item ->
    acc.dropShadow(
        shape = shape,
        shadow = Shadow(
            radius = item.blur,
            color = item.color,
            spread = item.spread,
            offset = DpOffset(x = item.offsetX, y = item.offsetY),
        ),
    )
}

/**
 * Draws Liquid Glass's subtle 1 dp top specular edge (`_TopHighlightPainter` in `hp_theme.dart`)
 * without triggering a full-card `clip` stencil pass (stage-b.md §6.2 S6).
 */
public fun Modifier.hpTopHighlight(color: Color?, cornerRadius: Dp): Modifier {
    if (color == null) return this
    return drawWithContent {
        drawContent()
        val rx = min(a = cornerRadius.toPx(), b = size.width / 2f)
        val ry = min(a = cornerRadius.toPx(), b = size.height / 2f)
        // A dp as in today's app, where one pixel would be lost in the box's border.
        val line = 1.dp.toPx()
        val middle = line / 2f
        val cornerInset = if (rx <= 0f || ry <= middle) {
            0f
        } else {
            val ratio = (ry - middle) / ry
            val sq = max(a = 0f, b = 1f - ratio * ratio)
            rx * (1f - sqrt(sq))
        }
        val inset = max(a = rx * 0.35f, b = cornerInset)
        val right = size.width - inset
        if (right > inset) {
            drawLine(
                color = color,
                start = Offset(x = inset, y = middle),
                end = Offset(x = right, y = middle),
                strokeWidth = line,
            )
        }
    }
}

/** Decoration for `.surf` controls (`HpTokens.surfaceDecoration`). */
public fun Modifier.hpSurface(colors: HpColors, cornerRadius: Dp, color: Color = colors.surface): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .background(color = color, shape = shape)
        .border(width = 1.dp, color = colors.hairBorder, shape = shape)
        .hpTopHighlight(colors.hairTopHighlight, cornerRadius)
}

/**
 * Room for a box's edge. Today's app's boxes move what is in them in by their border, Compose's
 * border doesn't: this goes after a box's decoration and before its padding.
 */
public fun Modifier.hpInsideEdge(width: Dp = 1.dp): Modifier = padding(width)

/** Decoration for `.raised` pills and buttons (`HpTokens.raisedDecoration`). */
public fun Modifier.hpRaised(colors: HpColors, cornerRadius: Dp, color: Color = colors.raised): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    return this
        .hpShadows(colors.raisedShadows, shape)
        .background(color = color, shape = shape)
        .border(width = 1.dp, color = colors.raisedBorder, shape = shape)
        .hpTopHighlight(colors.raisedTopHighlight, cornerRadius)
}
