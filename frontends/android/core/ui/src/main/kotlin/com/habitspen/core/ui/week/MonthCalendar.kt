package com.habitspen.core.ui.week

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpSlideLabel
import com.habitspen.core.designsystem.controls.HpSlidePager
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberHpSlideController
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.MONTH_LONG
import com.habitspen.core.model.WEEKDAY_LONG
import com.habitspen.core.model.monthYear
import com.habitspen.core.model.weekdayIndex
import com.habitspen.core.ui.R
import com.habitspen.core.ui.ScaleDown
import java.time.LocalDate
import java.time.YearMonth

private const val DAYS_IN_WEEK = 7
private const val ROWS = 6
private const val CIRCLE_MS = 220
private const val DAY_PRESSED = 0.88f
private const val DAY_PRESS_MS = 120
private const val DEAD_ALPHA = 0.38f
private val DAY_HEIGHT = 48.dp
private val CIRCLE = 36.dp
private val NUDGE = 3.dp

/** Space between two months while the calendar slides (`hpMonthPageGap`). */
private val PAGE_GAP = 24.dp

/** The last month the calendar goes to. */
private val LAST_MONTH: YearMonth = YearMonth.of(2200, 12)

/** The days the calendar marks, and how far back it goes. */
@Immutable
public data class CalendarDays(
    /** Today: it has a ring. */
    val today: LocalDate,
    /** The day being shown: it is filled. */
    val selected: LocalDate,
    /** The first month that can be shown. */
    val earliest: YearMonth,
    /** The last day that can be picked, or null for any: later days are muted and dead. */
    val latest: LocalDate? = null,
)

/** The days of [month] from the Monday before it, null where another month begins or ends. */
public fun monthCells(month: YearMonth): List<LocalDate?> {
    val before = month.atDay(1).weekdayIndex
    val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val filled = List<LocalDate?>(before) { null } + days
    val after = (DAYS_IN_WEEK - filled.size % DAYS_IN_WEEK) % DAYS_IN_WEEK
    return filled + List(after) { null }
}

/** [day] as "December 23", with its year when [withYear]. */
internal fun monthDayLong(day: LocalDate, withYear: Boolean): String {
    val base = "${MONTH_LONG[day.monthValue - 1]} ${day.dayOfMonth}"
    return if (withYear) "$base, ${day.year}" else base
}

/**
 * The month calendar Today's week strip unfolds into (`_buildMonthCalendar`). Months follow the
 * finger or the two buttons; every month has six rows, so nothing below moves. Picking a day leaves
 * it open.
 */
@Composable
public fun MonthCalendar(
    month: YearMonth,
    days: CalendarDays,
    onMonth: (YearMonth) -> Unit,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val slide = rememberHpSlideController<YearMonth>()
    val previous = { from: YearMonth -> from.minusMonths(1).takeIf { it >= days.earliest } }
    val lastMonth = days.latest?.let(YearMonth::from) ?: LAST_MONTH
    val next = { from: YearMonth -> from.plusMonths(1).takeIf { it <= lastMonth } }
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HpCircleButton(
                icon = HpUiIcons.CL,
                iconSize = 18.dp,
                contentDescription = stringResource(R.string.ui_month_previous),
                onClick = { previous(month)?.let(onMonth) },
                enabled = previous(month) != null,
                raised = true,
                haptic = null,
                nudge = -NUDGE,
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                HpSlideLabel(
                    controller = slide,
                    fallback = month,
                    labelFor = { monthYear(it) },
                    style = HpType.heading(sizeSp = 18f),
                )
            }
            HpCircleButton(
                icon = HpUiIcons.CR,
                iconSize = 18.dp,
                contentDescription = stringResource(R.string.ui_month_next),
                onClick = { next(month)?.let(onMonth) },
                enabled = next(month) != null,
                raised = true,
                haptic = null,
                nudge = NUDGE,
            )
        }
        WeekdayInitials()
        HpSlidePager(
            current = month,
            prev = previous,
            next = next,
            compare = { a, b -> a.compareTo(b) },
            onSettled = onMonth,
            controller = slide,
            pageGap = PAGE_GAP,
        ) { shown ->
            MonthPage(month = shown, days = days, onPick = onPick)
        }
    }
}

@Composable
private fun WeekdayInitials() {
    Row(modifier = Modifier.padding(top = 12.dp, bottom = 6.dp).clearAndSetSemantics {}) {
        for (name in WEEKDAY_LONG) {
            BasicText(
                text = name.take(1),
                modifier = Modifier.weight(1f),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = HpTheme.colors.muted,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

@Composable
private fun MonthPage(month: YearMonth, days: CalendarDays, onPick: (LocalDate) -> Unit) {
    val cells = monthCells(month)
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Top) {
        for (row in 0 until ROWS) {
            Row {
                for (column in 0 until DAYS_IN_WEEK) {
                    val day = cells.getOrNull(row * DAYS_IN_WEEK + column)
                    if (day == null) {
                        Spacer(modifier = Modifier.weight(1f).height(DAY_HEIGHT))
                    } else {
                        MonthDay(day = day, days = days, onPick = onPick, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthDay(day: LocalDate, days: CalendarDays, onPick: (LocalDate) -> Unit, modifier: Modifier) {
    val colors = HpTheme.colors
    val isSelected = day == days.selected
    val isToday = day == days.today
    val isFuture = day.isAfter(days.today)
    val isDead = days.latest != null && day.isAfter(days.latest)
    // A day that can't be picked is no preview of anything: it has its name only.
    val spoken = monthDaySpoken(day = day, today = days.today, isDead = isDead)
    val fill = if (colors.isDark) colors.reverse else colors.hover
    val circle = animateColorAsState(
        targetValue = if (isSelected) fill else fill.copy(alpha = 0f),
        animationSpec = HpTheme.motion.slide(durationMs = CIRCLE_MS),
        label = "MonthDayCircle",
    )
    val ring = if (isToday && !isSelected) {
        Modifier.border(width = 1.5.dp, color = colors.accent, shape = CircleShape)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .height(DAY_HEIGHT)
            .hpPress(
                onClick = { onPick(day) },
                enabled = !isDead,
                pressedScale = DAY_PRESSED,
                durationMs = DAY_PRESS_MS,
                haptic = null,
                minTapSize = 0.dp,
            )
            .clearAndSetSemantics {
                contentDescription = spoken
                selected = isSelected
                if (isDead) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.size(CIRCLE).drawBehind { drawCircle(color = circle.value) }.then(ring),
            contentAlignment = Alignment.Center,
        ) {
            DayNumber(day = day, isSelected = isSelected, isToday = isToday, isFuture = isFuture, isDead = isDead)
        }
    }
}

// Reason: a day and the four ways it can stand are what its number looks like.
@Suppress("LongParameterList")
@Composable
private fun DayNumber(day: LocalDate, isSelected: Boolean, isToday: Boolean, isFuture: Boolean, isDead: Boolean) {
    val colors = HpTheme.colors
    val color = when {
        // Faint: a day that can't be picked must not look like one that can.
        isDead -> colors.muted.copy(alpha = DEAD_ALPHA)

        isSelected && colors.isDark -> colors.reverseInk

        isFuture && !isSelected -> colors.muted

        else -> colors.ink
    }
    ScaleDown(modifier = Modifier.padding(horizontal = 3.dp)) {
        BasicText(
            text = day.dayOfMonth.toString(),
            style = HpType.body(
                sizeSp = 15f,
                weight = if (isSelected || isToday) FontWeight.Bold else FontWeight.SemiBold,
                color = color,
                lineHeightMultiple = 1f,
                tabular = true,
            ),
        )
    }
}

/** "December 23, today", "January 2, 2027, future preview". */
@Composable
private fun monthDaySpoken(day: LocalDate, today: LocalDate, isDead: Boolean): String {
    val name = monthDayLong(day = day, withYear = day.year != today.year)
    return when {
        isDead -> name
        day == today -> stringResource(R.string.ui_day_today, name)
        day.isAfter(today) -> stringResource(R.string.ui_day_future_preview, name)
        else -> name
    }
}
