package com.habitspen.core.ui.week

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpCrownIcon
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.mixColors
import com.habitspen.core.model.WEEKDAY_LONG
import com.habitspen.core.model.weekdayIndex
import com.habitspen.core.ui.R
import com.habitspen.core.ui.ScaleDown
import java.time.LocalDate

private const val SWAP_MS = 180
private const val CROWN_IN_MS = 440
private const val CROWN_OUT_MS = 240
private const val DAY_PRESSED = 0.92f
private const val PILL_FROM = 0.92f
private const val HALF = 0.5f

/** One day of the week strip (`WeekBarData` in `today_view.dart`). */
@Immutable
public data class WeekDayState(
    /** The day. */
    val day: LocalDate,
    /** Still to come: it says "planned" and no score. */
    val isFuture: Boolean,
    /** It is today. */
    val isToday: Boolean,
    /** The day's score, 0 when nothing counts. */
    val score: Int,
    /** Everything due was done: it wears the crown. */
    val perfect: Boolean,
    /** It lies in another year than today, so TalkBack names the year. */
    val otherYear: Boolean = false,
)

/** Which day is highlighted, and the one fading out. */
@Stable
private class Highlight(initial: Int) {
    private var from by mutableIntStateOf(initial)
    private var to by mutableIntStateOf(initial)
    private val clock = Animatable(1f)

    /** How much of the highlight day [i] has now. */
    fun weight(i: Int): Float {
        val t = EaseOut.transform(clock.value)
        return when (i) {
            to -> if (from == to) 1f else t
            from -> 1f - t
            else -> 0f
        }
    }

    suspend fun moveTo(next: Int, motion: HpMotion) {
        if (next == to) return
        // A tap half-way starts from whichever day was showing more.
        val start = if (clock.value >= HALF) to else from
        if (motion.isFull) clock.snapTo(0f)
        from = start
        to = next
        clock.animateTo(targetValue = 1f, animationSpec = motion.motionTween(SWAP_MS, easing = LinearEasing))
    }
}

/**
 * The seven days of a week (`TodayWeekStripRow`): letter and number in a pill, a gold crown above a
 * perfect day. A new pick fades in where it is; nothing slides. Without [onPick] it is only a
 * picture.
 */
@Composable
public fun WeekStrip(
    days: List<WeekDayState>,
    selectedIndex: Int,
    modifier: Modifier = Modifier,
    onPick: ((LocalDate) -> Unit)? = null,
) {
    val motion = HpTheme.motion
    val highlight = remember { Highlight(selectedIndex) }
    LaunchedEffect(selectedIndex) { highlight.moveTo(next = selectedIndex, motion = motion) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.clearAndSetSemantics {}) {
            for (day in days) {
                Box(modifier = Modifier.weight(1f).height(16.dp), contentAlignment = Alignment.Center) {
                    WeekCrown(visible = day.perfect)
                }
            }
        }
        Row {
            days.forEachIndexed { i, day ->
                WeekDay(
                    day = day,
                    selected = i == selectedIndex,
                    weight = { highlight.weight(i) },
                    onPick = onPick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun WeekDay(
    day: WeekDayState,
    selected: Boolean,
    weight: () -> Float,
    onPick: ((LocalDate) -> Unit)?,
    modifier: Modifier,
) {
    val spoken = weekDaySpoken(day)
    val touch = if (onPick == null) {
        Modifier.clearAndSetSemantics {}
    } else {
        Modifier
            .hpPress(onClick = { onPick(day.day) }, pressedScale = DAY_PRESSED, haptic = null)
            .clearAndSetSemantics {
                contentDescription = spoken
                this.selected = selected
            }
    }
    Box(modifier = modifier.then(touch).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
        ScaleDown { DayPill(day = day, selected = selected, weight = weight) }
    }
}

@Composable
private fun DayPill(day: WeekDayState, selected: Boolean, weight: () -> Float) {
    val colors = HpTheme.colors
    val fill = if (colors.isDark) colors.reverse else colors.hover
    val inkOn = if (colors.isDark) colors.reverseInk else colors.ink
    val letterOn = inkOn.copy(alpha = if (colors.isDark) 0.78f else 0.72f)
    val ring = colors.accent.takeIf { !selected && day.isToday }
    val numberOff = if (day.isFuture) colors.muted else colors.ink
    Box(
        modifier = Modifier
            .size(width = 34.dp, height = 54.dp)
            .drawBehind { drawDayPill(weight = weight(), fill = fill, ring = ring) }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        ScaleDown {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                BasicText(
                    text = WEEKDAY_LONG[day.day.weekdayIndex].take(1),
                    color = ColorProducer { mixColors(start = colors.muted, stop = letterOn, fraction = weight()) },
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, lineHeightMultiple = 1.1f),
                )
                BasicText(
                    text = day.day.dayOfMonth.toString(),
                    color = ColorProducer { mixColors(start = numberOff, stop = inkOn, fraction = weight()) },
                    style = HpType.body(
                        sizeSp = 14f,
                        weight = FontWeight.Bold,
                        lineHeightMultiple = 1f,
                        tabular = true,
                    ),
                )
            }
        }
    }
}

private fun DrawScope.drawDayPill(weight: Float, fill: Color, ring: Color?) {
    val radius = 17.dp.toPx()
    if (weight > 0f) {
        val scale = PILL_FROM + (1f - PILL_FROM) * weight
        val drawn = Size(width = size.width * scale, height = size.height * scale)
        drawRoundRect(
            color = fill,
            topLeft = Offset(x = (size.width - drawn.width) / 2f, y = (size.height - drawn.height) / 2f),
            size = drawn,
            cornerRadius = CornerRadius(radius * scale),
            alpha = weight,
        )
    }
    if (ring != null && weight < HALF) {
        val line = 1.5.dp.toPx()
        drawRoundRect(
            color = ring,
            topLeft = Offset(x = line / 2f, y = line / 2f),
            size = Size(width = size.width - line, height = size.height - line),
            cornerRadius = CornerRadius(radius - line / 2f),
            style = Stroke(width = line),
        )
    }
}

private const val CROWN_LARGEST = 1.35f
private const val CROWN_FADE = 1.4f

/** The crown pops in on a perfect day and shrinks away when the day is no longer one. */
@Composable
private fun WeekCrown(visible: Boolean) {
    val motion = HpTheme.motion
    val shown = animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = motion.motionTween(if (visible) CROWN_IN_MS else CROWN_OUT_MS, easing = LinearEasing),
        label = "WeekCrown",
    )
    HpCrownIcon(
        modifier = Modifier.graphicsLayer {
            val v = shown.value
            val eased = if (visible) HpEasing.SpringTick.transform(v) else EaseInCubic.transform(v)
            val scale = (0.3f + 0.7f * eased).coerceIn(minimumValue = 0f, maximumValue = CROWN_LARGEST)
            alpha = (v * CROWN_FADE).coerceIn(minimumValue = 0f, maximumValue = 1f)
            scaleX = scale
            scaleY = scale
        },
        size = 14.dp,
    )
}

/** "Wednesday December 23, score 75%, today", with the year when it isn't this one. */
@Composable
private fun weekDaySpoken(state: WeekDayState): String {
    var text = stringResource(
        R.string.ui_day_name,
        WEEKDAY_LONG[state.day.weekdayIndex],
        monthDayLong(day = state.day, withYear = state.otherYear),
    )
    text = if (state.isFuture) {
        stringResource(R.string.ui_day_planned, text)
    } else {
        stringResource(R.string.ui_day_score, text, state.score)
    }
    if (state.perfect) text = stringResource(R.string.ui_day_perfect, text)
    if (state.isToday) text = stringResource(R.string.ui_day_today, text)
    return text
}
