package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpSlideController
import com.habitspen.core.designsystem.controls.HpSlideLabel
import com.habitspen.core.designsystem.controls.HpSlidePager
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberHpSlideController
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WEEKDAY_LONG
import com.habitspen.core.model.groupDigits
import com.habitspen.core.model.longDateLabel
import com.habitspen.core.model.monthYear
import com.habitspen.core.model.weekdayIndex
import com.habitspen.feature.stats.R
import java.time.LocalDate
import java.time.YearMonth

private const val DAYS_IN_WEEK = 7
private const val ROWS = 6
private const val DAY_PRESSED = 0.9f
private const val OUT_OF_REACH_ALPHA = 0.45f
private const val SHADES = 6
private val CARD = 28.dp
private val CELL_RADIUS = 11.dp
private val GAP_HALF = 3.dp
private val PAGE_GAP = 24.dp
private val ARROW_NUDGE = 1.dp
private val OUTLINE = 1.5.dp
private val TODAY_RING = 1.8.dp
private val PICKED_RING = 2.2.dp
private val LEGEND_SWATCH = 12.dp

/** The month calendar of one habit, its legend and the picked day (H-03, H-04). */
@Composable
internal fun HabitCalendarCard(
    state: HabitPageUiState.Shown,
    onEvent: (HabitPageEvent) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val calendar = state.calendar
    val isPercent = state.header.kind == HabitKind.PERCENT
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = HpSpace.L)
            .hpSurface(colors, CARD, colors.card)
            .hpInsideEdge()
            .padding(18.dp),
    ) {
        Months(calendar = calendar, isPercent = isPercent, onEvent = onEvent)
        Legend(isPercent)
        calendar.picked?.let { day ->
            PickedDay(day = day, today = calendar.today, draft = state.draft, onEvent = onEvent, onOpenDay = onOpenDay)
        }
    }
}

@Composable
private fun Months(calendar: HabitCalendarState, isPercent: Boolean, onEvent: (HabitPageEvent) -> Unit) {
    val slide = rememberHpSlideController<YearMonth>()
    val previous = { from: YearMonth -> from.minusMonths(1).takeIf { it >= calendar.first } }
    val next = { from: YearMonth -> from.plusMonths(1).takeIf { it <= calendar.last } }
    val show = { month: YearMonth -> onEvent(HabitPageEvent.ShowMonth(month)) }
    MonthHeader(
        calendar = calendar,
        isPercent = isPercent,
        slide = slide,
        onPrevious = previous(calendar.shown)?.let { month -> { show(month) } },
        onNext = next(calendar.shown)?.let { month -> { show(month) } },
    )
    WeekdayInitials()
    HpSlidePager(
        current = calendar.shown,
        prev = previous,
        next = next,
        compare = { a, b -> a.compareTo(b) },
        onSettled = show,
        controller = slide,
        pageGap = PAGE_GAP,
    ) { month ->
        MonthDays(
            month = calendar.months.firstOrNull { it.month == month },
            picked = calendar.picked?.day,
            today = calendar.today,
            onPick = { onEvent(HabitPageEvent.PickDay(it)) },
        )
    }
}

@Composable
private fun MonthHeader(
    calendar: HabitCalendarState,
    isPercent: Boolean,
    slide: HpSlideController<YearMonth>,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
) {
    val colors = HpTheme.colors
    val subtitles = calendar.months.associate { it.month to subtitle(it, isPercent) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        // The month on the left and both arrows on the right, as today's app has them.
        Column(modifier = Modifier.weight(1f)) {
            HpSlideLabel(
                controller = slide,
                fallback = calendar.shown,
                labelFor = { monthYear(it) },
                style = HpType.heading(sizeSp = 20f, letterSpacingSp = -0.3f),
            )
            HpSlideLabel(
                controller = slide,
                fallback = calendar.shown,
                labelFor = { subtitles[it].orEmpty() },
                style = HpType.body(sizeSp = 14f),
                color = colors.muted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        HpCircleButton(
            icon = HpUiIcons.CL,
            contentDescription = stringResource(R.string.stats_month_previous),
            onClick = { onPrevious?.invoke() },
            enabled = onPrevious != null,
            raised = true,
            nudge = -ARROW_NUDGE,
            modifier = Modifier.padding(start = HpSpace.S),
        )
        HpCircleButton(
            icon = HpUiIcons.CR,
            contentDescription = stringResource(R.string.stats_month_next),
            onClick = { onNext?.invoke() },
            enabled = onNext != null,
            raised = true,
            nudge = ARROW_NUDGE,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

/** *"18 of 24 due days done"*. */
@Composable
private fun subtitle(month: HabitMonth, isPercent: Boolean): String {
    if (month.due == 0) return stringResource(R.string.habit_no_due)
    val id = if (isPercent) R.plurals.habit_due_progress else R.plurals.habit_due_done
    return pluralStringResource(id = id, count = month.due, groupDigits(month.due), groupDigits(month.done))
}

@Composable
private fun WeekdayInitials() {
    Row(modifier = Modifier.padding(top = 14.dp, bottom = 5.dp).clearAndSetSemantics {}) {
        for (name in WEEKDAY_LONG) {
            BasicText(
                text = name.take(1),
                modifier = Modifier.weight(1f),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = HpTheme.colors.muted,
                    textAlign = TextAlign.Center,
                ),
            )
        }
    }
}

/** Six rows of square days in every month, so that nothing below moves while months slide past. */
@Composable
private fun MonthDays(month: HabitMonth?, picked: LocalDate?, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val before = month?.month?.atDay(1)?.weekdayIndex ?: 0
    Column(modifier = Modifier.fillMaxWidth()) {
        for (row in 0 until ROWS) {
            Row {
                for (column in 0 until DAYS_IN_WEEK) {
                    val day = month?.days?.getOrNull(row * DAYS_IN_WEEK + column - before)
                    Box(modifier = Modifier.weight(1f).aspectRatio(1f).padding(GAP_HALF)) {
                        if (day != null) {
                            DayCell(
                                day = day,
                                isPicked = day.day == picked,
                                today = today,
                                onPick = onPick,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: HabitDay, isPicked: Boolean, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val colors = HpTheme.colors
    val isToday = day.day == today
    val shade = shadeOf(day)
    val shape = RoundedCornerShape(CELL_RADIUS)
    val spoken = daySpoken(day, today)
    val tap = if (day.canPick) Modifier.hpPress(onClick = { onPick(day.day) }, pressedScale = DAY_PRESSED) else Modifier
    val ground = if (shade == null) Modifier else Modifier.background(colors.calendarShade(shade), shape)
    // One edge only: the picked day's, else today's, else the outline of a day without a shade.
    val edge = when {
        isPicked -> Modifier.border(PICKED_RING, colors.ink, shape)
        isToday -> Modifier.border(TODAY_RING, colors.accent, shape)
        shade == null -> Modifier.border(OUTLINE, colors.lineStrong, shape)
        else -> Modifier
    }
    Box(
        modifier = tap
            .fillMaxWidth()
            .aspectRatio(1f)
            .alpha(if (day.canPick) 1f else OUT_OF_REACH_ALPHA)
            .then(ground)
            .then(edge)
            .clearAndSetSemantics {
                contentDescription = spoken
                selected = isPicked
                if (day.canPick) {
                    onClick {
                        onPick(day.day)
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = day.day.dayOfMonth.toString(),
            maxLines = 1,
            style = HpType.body(
                sizeSp = 14f,
                weight = if (isToday) FontWeight.Bold else FontWeight.SemiBold,
                color = shade?.let(colors::calendarShadeText) ?: colors.muted,
            ),
        )
    }
}

/** The fill of a day, 0 to 5, or null for a day that is only outlined. */
private fun shadeOf(day: HabitDay): Int? {
    val value = day.value
    return when {
        value != null -> HpColors.shadeLevel(value.toDouble())
        day.status == HabitDayStatus.MISSED -> 0
        else -> null
    }
}

/** *"Thu, 5 Nov: Done, note: …"*, today with *"(today)"* after its date. */
@Composable
private fun daySpoken(day: HabitDay, today: LocalDate): String {
    val date = longDateLabel(day.day, today)
    val named = if (day.day == today) stringResource(R.string.habit_day_spoken_today, date) else date
    val said = stringResource(R.string.habit_day_spoken, named, statusText(day))
    val note = if (day.note.isEmpty()) "" else stringResource(R.string.habit_day_spoken_note, day.note)
    return said + note
}

/** *"Not due · Missed · Done"*, or for percentages the six steps between less and more. */
@Composable
internal fun Legend(isPercent: Boolean) {
    val colors = HpTheme.colors
    // Wraps, as large text needs two lines.
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(top = HpSpace.M).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        LegendItem(label = stringResource(R.string.habit_legend_not_due), fill = null)
        if (isPercent) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                LegendWords(stringResource(R.string.habit_legend_less))
                for (level in 0 until SHADES) Swatch(colors.calendarShade(level))
                LegendWords(stringResource(R.string.habit_legend_more))
            }
        } else {
            LegendItem(label = stringResource(R.string.habit_legend_missed), fill = colors.calendarShade(0))
            LegendItem(label = stringResource(R.string.habit_legend_done), fill = colors.calendarShade(SHADES - 1))
        }
    }
}

@Composable
private fun LegendItem(label: String, fill: Color?) {
    Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.XS), verticalAlignment = Alignment.CenterVertically) {
        Swatch(fill)
        LegendWords(label)
    }
}

@Composable
private fun LegendWords(text: String) {
    BasicText(text = text, maxLines = 1, style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted))
}

@Composable
private fun Swatch(fill: Color?) {
    val shape = RoundedCornerShape(4.dp)
    val ground = if (fill == null) {
        Modifier.border(OUTLINE, HpTheme.colors.lineStrong, shape)
    } else {
        Modifier.background(fill, shape)
    }
    Box(modifier = Modifier.size(LEGEND_SWATCH).then(ground))
}
