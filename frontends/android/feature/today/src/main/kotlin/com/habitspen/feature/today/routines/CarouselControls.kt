package com.habitspen.feature.today.routines

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.today.R
import com.habitspen.feature.today.TodayRoutines
import kotlin.math.max
import kotlin.math.roundToInt

private const val DOT_MS = 380
private const val DOTS_SCROLL_MS = 240
private const val CURRENT_FADE_MS = 220
private const val CURRENT_PRESSED = 0.94f

/** A dot with its room, and the longer dot of the middle card, half of it. */
private val DOT_STEP = 13.dp
private val ACTIVE_HALF = 12.dp
private val LEAST_DOTS = 48.dp

/** Where the dots and *Current* stand in the row (`_RenderRoutineControlsBar`). */
private class ControlPlaces(val dots: IntOffset, val button: IntOffset, val height: Int)

private fun Density.controlPlaces(width: Int, side: Int, room: Int, dots: IntSize, button: IntSize?): ControlPlaces {
    val centred = (width - dots.width) / 2
    if (button == null) {
        return ControlPlaces(
            dots = IntOffset(x = max(a = side, b = centred), y = 0),
            button = IntOffset.Zero,
            height = dots.height,
        )
    }
    val buttonX = max(a = side, b = width - side - button.width)
    if (room < LEAST_DOTS.roundToPx()) {
        val below = dots.height + 6.dp.roundToPx()
        return ControlPlaces(
            dots = IntOffset(x = max(a = side, b = centred), y = 0),
            button = IntOffset(x = buttonX, y = below),
            height = below + button.height,
        )
    }
    val fits = centred >= side && centred + dots.width <= side + room
    val dotsX = if (fits) centred else side + (room - dots.width) / 2
    val height = maxOf(a = 44.dp.roundToPx(), b = dots.height, c = button.height)
    return ControlPlaces(
        dots = IntOffset(x = dotsX, y = (height - dots.height) / 2),
        button = IntOffset(x = buttonX, y = (height - button.height) / 2),
        height = height,
    )
}

/**
 * The dots under the cards, and *Current* on today. The dots stand in the middle, stop well before
 * the button, and go above it when almost nothing is left for them.
 */
@Composable
internal fun CarouselControls(
    routines: TodayRoutines,
    active: Int,
    onGoTo: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = routines.current
    Layout(
        content = {
            Dots(routines = routines, active = active, onGoTo = onGoTo)
            if (current != null) CurrentButton(isShown = current == active, onClick = { onGoTo(current) })
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val side = (if (current == null) 18.dp else 14.dp).roundToPx()
        val whole = (width - 2 * side).coerceAtLeast(0)
        val button = measurables.getOrNull(1)?.measure(Constraints(maxWidth = whole))
        val room = if (button == null) whole else whole - button.width - 10.dp.roundToPx()
        val dotsRoom = if (room < LEAST_DOTS.roundToPx()) whole else room
        val dots = measurables.first().measure(Constraints(maxWidth = dotsRoom))
        val places = controlPlaces(
            width = width,
            side = side,
            room = room,
            dots = IntSize(width = dots.width, height = dots.height),
            button = button?.let { IntSize(width = it.width, height = it.height) },
        )
        layout(width = width, height = places.height) {
            dots.place(places.dots)
            button?.place(places.button)
        }
    }
}

@Composable
private fun Dots(routines: TodayRoutines, active: Int, onGoTo: (Int) -> Unit) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val last = routines.cards.lastIndex
    val spoken = stringResource(R.string.today_routine_place_cd, active + 1, last + 1, routines.cards[active].name)
    val scroll = rememberScrollState()
    KeepDotInView(active = active, scroll = scroll)
    Row(
        modifier = Modifier
            .clearAndSetSemantics {
                contentDescription = spoken
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = active.toFloat(),
                    range = 0f..last.toFloat(),
                    steps = (last - 1).coerceAtLeast(0),
                )
                setProgress { wanted ->
                    val target = wanted.roundToInt().coerceIn(minimumValue = 0, maximumValue = last)
                    if (target != active) onGoTo(target)
                    target != active
                }
            }
            .horizontalScroll(scroll),
    ) {
        for (index in 0..last) {
            val width by animateDpAsState(
                targetValue = if (index == active) 18.dp else 7.dp,
                animationSpec = motion.slide(DOT_MS),
                label = "dot width",
            )
            val color by animateColorAsState(
                targetValue = if (index == active) colors.accent else colors.lineStrong,
                animationSpec = motion.slide(DOT_MS),
                label = "dot colour",
            )
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onGoTo(index) }
                    .padding(horizontal = 3.dp, vertical = 6.dp)
                    .width(width)
                    .height(7.dp)
                    .background(color = color, shape = CircleShape),
            )
        }
    }
}

/** With many Routines the dots themselves scroll; the middle card's dot stays in view. */
@Composable
private fun KeepDotInView(active: Int, scroll: ScrollState) {
    val motion = HpTheme.motion
    val density = LocalDensity.current
    var isPlaced by remember { mutableStateOf(false) }
    LaunchedEffect(key1 = active, key2 = scroll.maxValue, key3 = scroll.viewportSize) {
        if (scroll.maxValue == 0 || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val middle = with(density) { (DOT_STEP * active + ACTIVE_HALF).toPx() }
        val target = (middle - scroll.viewportSize / 2f).roundToInt().coerceIn(
            minimumValue = 0,
            maximumValue = scroll.maxValue,
        )
        if (isPlaced) {
            scroll.animateScrollTo(value = target, animationSpec = motion.slide(DOTS_SCROLL_MS, HpEasing.EaseSlide))
        } else {
            isPlaced = true
            scroll.scrollTo(target)
        }
    }
}

/** Slides to the Routine whose time it is; quiet once that one is in the middle. */
@Composable
private fun CurrentButton(isShown: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val tint = if (isShown) colors.muted else colors.accent
    val spoken = stringResource(if (isShown) R.string.today_current_shown_cd else R.string.today_current_cd)
    val wash = colors.accent.copy(alpha = if (colors.isDark) 0.18f else 0.12f)
    val ground by animateColorAsState(
        targetValue = if (isShown) Color.Transparent else wash,
        animationSpec = HpTheme.motion.fade(CURRENT_FADE_MS),
        label = "current",
    )
    Row(
        modifier = Modifier
            .semantics { contentDescription = spoken }
            .hpPress(
                onClick = onClick,
                enabled = !isShown,
                pressedScale = CURRENT_PRESSED,
                haptic = null,
                minTapSize = 44.dp,
            )
            .wrapContentHeight()
            .background(color = ground, shape = CircleShape)
            .border(width = 1.dp, color = if (isShown) colors.hairBorder else Color.Transparent, shape = CircleShape)
            .padding(start = 10.dp, top = 6.dp, end = 13.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        HpIcon(icon = HpUiIcons.CLOCK, size = 16.dp, tint = tint, strokeWidth = 2f)
        BasicText(
            text = stringResource(R.string.today_current),
            modifier = Modifier.clearAndSetSemantics {},
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = tint,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
    }
}
