package com.habitspen.feature.stats.page

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.MONTH_SHORT
import com.habitspen.core.model.WEEKDAY_SHORT
import com.habitspen.core.model.weekdayIndex
import com.habitspen.feature.stats.R
import java.time.LocalDate
import kotlin.math.roundToInt

internal val CARD_RADIUS = 24.dp
internal val TILE_RADIUS = 22.dp

// The plan's "large text": 14 sp drawn as 20 dp or more.
private const val LARGE_PROBE_SP = 14f
private val LARGE_FROM = 20.dp

/** True when the phone's text is large enough that things side by side move under each other. */
@Composable
internal fun isLargeText(): Boolean = with(LocalDensity.current) { HpType.sp(LARGE_PROBE_SP).toDp() >= LARGE_FROM }

/** *"Today, 25 Nov"*, *"Yesterday, 24 Nov"*, *"Thu, 5 Nov"* or *"Thu, 5 Nov 2025"*: always with the month. */
@Composable
internal fun dayLabel(day: LocalDate, today: LocalDate): String {
    val name = "${day.dayOfMonth} ${MONTH_SHORT[day.monthValue - 1]}"
    val year = if (day.year == today.year) "" else " ${day.year}"
    return when (day) {
        today -> stringResource(R.string.stats_day_today, name)
        today.minusDays(1) -> stringResource(R.string.stats_day_yesterday, name + year)
        else -> "${WEEKDAY_SHORT[day.weekdayIndex]}, $name$year"
    }
}

/** A number that counts up from nothing when it is first shown, and on to its next value after that. */
@Composable
internal fun CountUp(value: Int, style: TextStyle, durationMs: Int, modifier: Modifier = Modifier) {
    var target by remember { mutableStateOf(0f) }
    LaunchedEffect(value) {
        // One frame at the start value, so there is somewhere to count from.
        withFrameNanos {}
        target = value.toFloat()
    }
    val counting = animateFloatAsState(
        targetValue = target,
        animationSpec = HpTheme.motion.slide(durationMs = durationMs, easing = HpEasing.EaseOut),
        label = "CountUp",
    )
    // Rounded as in today's app: cut off, the last number would only come with the very end.
    val shown by remember(counting) { derivedStateOf { counting.value.roundToInt() } }
    BasicText(text = shown.toString(), style = style, maxLines = 1, modifier = modifier)
}

/**
 * One slice of a card whose rows are separate items of a list: the whole card is drawn and cut to
 * this slice, so the rounded corners and the edge come out only at its two ends. What is in it
 * stands inside that edge, as in today's app.
 */
internal fun Modifier.cardSlice(colors: HpColors, isFirst: Boolean, isLast: Boolean): Modifier = drawBehind {
    val radius = CARD_RADIUS.toPx()
    val hair = 1.dp.toPx()
    val above = if (isFirst) 0f else radius * 2
    val below = if (isLast) 0f else radius * 2
    clipRect {
        drawRoundRect(
            color = colors.card,
            topLeft = Offset(x = 0f, y = -above),
            size = Size(width = size.width, height = size.height + above + below),
            cornerRadius = CornerRadius(radius),
        )
        drawRoundRect(
            color = colors.hairBorder,
            topLeft = Offset(x = hair / 2, y = hair / 2 - above),
            size = Size(width = size.width - hair, height = size.height - hair + above + below),
            cornerRadius = CornerRadius(radius - hair / 2),
            style = Stroke(width = hair),
        )
    }
}
    .then(if (isFirst) Modifier.hpTopHighlight(colors.hairTopHighlight, CARD_RADIUS) else Modifier)
    .padding(start = 1.dp, top = if (isFirst) 1.dp else 0.dp, end = 1.dp, bottom = if (isLast) 1.dp else 0.dp)

/**
 * A number tile's ground, with room for its edge. Today's app's dark tile has a border only in
 * Liquid Glass, so only there does what is in it move in.
 */
internal fun Modifier.statTile(colors: HpColors, isReversed: Boolean): Modifier {
    if (!isReversed) return hpSurface(colors, TILE_RADIUS, colors.card).hpInsideEdge()
    val shape = RoundedCornerShape(TILE_RADIUS)
    val filled = background(colors.reverse, shape)
    if (!colors.isGlass) return filled
    return filled
        .border(1.dp, colors.raisedBorder, shape)
        .hpTopHighlight(colors.raisedTopHighlight, TILE_RADIUS)
        .hpInsideEdge()
}
