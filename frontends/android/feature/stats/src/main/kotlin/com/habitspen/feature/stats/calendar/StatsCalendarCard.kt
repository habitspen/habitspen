package com.habitspen.feature.stats.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpPillButton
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
import com.habitspen.core.designsystem.theme.mixColors
import com.habitspen.core.model.WEEKDAY_LONG
import com.habitspen.core.model.groupDigits
import com.habitspen.core.model.monthYear
import com.habitspen.core.model.weekdayIndex
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.StatsCalendar
import com.habitspen.feature.stats.figures.StatsDay
import com.habitspen.feature.stats.figures.StatsDayKind
import com.habitspen.feature.stats.figures.StatsMonth
import com.habitspen.feature.stats.page.CARD_RADIUS
import com.habitspen.feature.stats.page.dayLabel
import com.habitspen.feature.stats.page.isLargeText
import java.time.LocalDate
import java.time.YearMonth

private const val DAYS_IN_WEEK = 7
private const val ROWS = 6
private const val DAY_PRESSED = 0.9f
private const val SHADE_FROM = 0.2f
private const val SHADE_PER_PERCENT = 0.008f
private const val FAINT_ALPHA = 0.65f
private const val CONTRAST_OFFSET = 0.05f

// 48 dp for the day and 3 dp on each side of it, which belong to it when tapped.
private val SLOT_HEIGHT = 54.dp
private val GAP_HALF = 3.dp
private val CELL_RADIUS = 10.dp
private val RING_RADIUS = 12.dp
private val PAGE_GAP = 24.dp

/** The month calendar of Stats with the picked day under it (S-02). */
@Composable
internal fun StatsCalendarCard(
    calendar: StatsCalendar,
    today: LocalDate,
    onMonth: (YearMonth) -> Unit,
    onPick: (LocalDate) -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val slide = rememberHpSlideController<YearMonth>()
    val previous = { from: YearMonth -> from.minusMonths(1).takeIf { it >= calendar.first } }
    val next = { from: YearMonth -> from.plusMonths(1).takeIf { it <= calendar.last } }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .hpSurface(colors, CARD_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(HpSpace.L),
    ) {
        MonthHeader(
            calendar = calendar,
            slide = slide,
            onPrevious = previous(calendar.shown)?.let { month -> { onMonth(month) } },
            onNext = next(calendar.shown)?.let { month -> { onMonth(month) } },
        )
        WeekdayInitials()
        HpSlidePager(
            current = calendar.shown,
            prev = previous,
            next = next,
            compare = { a, b -> a.compareTo(b) },
            onSettled = onMonth,
            controller = slide,
            pageGap = PAGE_GAP,
        ) { month ->
            MonthDays(
                month = calendar.months.firstOrNull { it.month == month },
                picked = calendar.picked?.day,
                today = today,
                onPick = onPick,
            )
        }
        calendar.picked?.let { PickedDay(day = it, today = today, onOpenDay = onOpenDay) }
    }
}

/** The month's name between the two arrows; a null step is one there is no month for. */
@Composable
private fun MonthHeader(
    calendar: StatsCalendar,
    slide: HpSlideController<YearMonth>,
    onPrevious: (() -> Unit)?,
    onNext: (() -> Unit)?,
) {
    val subtitles = calendar.months.associate { it.month to subtitle(it, calendar.last) }
    val hint = stringResource(R.string.stats_calendar_hint)
    Row(verticalAlignment = Alignment.CenterVertically) {
        HpCircleButton(
            icon = HpUiIcons.CL,
            contentDescription = stringResource(R.string.stats_month_previous),
            onClick = { onPrevious?.invoke() },
            enabled = onPrevious != null,
            raised = true,
            nudge = -GAP_HALF,
        )
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            HpSlideLabel(
                controller = slide,
                fallback = calendar.shown,
                labelFor = { monthYear(it) },
                style = HpType.display(
                    sizeSp = 18f,
                    letterSpacingSp = -0.2f,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ),
            )
            HpSlideLabel(
                controller = slide,
                fallback = calendar.shown,
                labelFor = { subtitles[it] ?: hint },
                modifier = Modifier.padding(top = 2.dp),
                style = HpType.body(sizeSp = 14f, lineHeightMultiple = HpType.INHERITED_LINE),
                color = HpTheme.colors.muted,
            )
        }
        HpCircleButton(
            icon = HpUiIcons.CR,
            contentDescription = stringResource(R.string.stats_month_next),
            onClick = { onNext?.invoke() },
            enabled = onNext != null,
            raised = true,
            nudge = GAP_HALF,
        )
    }
}

/** *"avg 74%"* for a finished month that has one, else what a tap does. */
@Composable
private fun subtitle(month: StatsMonth, current: YearMonth): String {
    val average = month.average
    return if (month.month == current || average == null) {
        stringResource(R.string.stats_calendar_hint)
    } else {
        stringResource(R.string.stats_calendar_average, average)
    }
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

/** Six rows in every month, so that nothing below moves while months slide past. */
@Composable
private fun MonthDays(month: StatsMonth?, picked: LocalDate?, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val before = month?.month?.atDay(1)?.weekdayIndex ?: 0
    Column(modifier = Modifier.fillMaxWidth()) {
        for (row in 0 until ROWS) {
            Row(modifier = Modifier.height(SLOT_HEIGHT)) {
                for (column in 0 until DAYS_IN_WEEK) {
                    val day = month?.days?.getOrNull(row * DAYS_IN_WEEK + column - before)
                    Box(modifier = Modifier.weight(1f).height(SLOT_HEIGHT)) {
                        if (day != null) DayCell(day, isPicked = day.day == picked, today = today, onPick = onPick)
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(day: StatsDay, isPicked: Boolean, today: LocalDate, onPick: (LocalDate) -> Unit) {
    val colors = HpTheme.colors
    val spoken = daySpoken(day, today)
    val tap = if (day.canPick) {
        Modifier.hpPress(onClick = { onPick(day.day) }, pressedScale = DAY_PRESSED, minTapSize = 0.dp)
    } else {
        Modifier
    }
    val ring = when {
        isPicked -> Modifier.border(2.dp, colors.accent, RoundedCornerShape(RING_RADIUS)).padding(4.dp)
        day.isToday -> Modifier.border(2.dp, colors.ink, RoundedCornerShape(RING_RADIUS)).padding(4.dp)
        else -> Modifier.padding(vertical = 2.dp)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(tap)
            .clearAndSetSemantics {
                contentDescription = spoken
                if (day.canPick) {
                    selected = isPicked
                    onClick {
                        onPick(day.day)
                        true
                    }
                }
            }
            .padding(GAP_HALF)
            .then(ring),
    ) {
        DayFace(day = day, isRinged = isPicked || day.isToday)
    }
}

@Composable
private fun DayFace(day: StatsDay, isRinged: Boolean) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(if (isRinged) CELL_RADIUS - 2.dp else CELL_RADIUS)
    val fill = dayFill(day, colors)
    val edge = when {
        day.kind == StatsDayKind.FUTURE -> colors.line
        day.kind == StatsDayKind.NOTHING_DUE && !isRinged -> colors.lineStrong
        else -> null
    }
    val outlined = if (edge == null) Modifier else Modifier.border(1.5.dp, edge, shape)
    Box(
        modifier = Modifier.fillMaxSize().background(fill, shape).then(outlined),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = day.day.dayOfMonth.toString(),
            maxLines = 1,
            softWrap = false,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = dayInk(day, fill, colors),
                lineHeightMultiple = 1f,
                tabular = true,
            ),
        )
    }
}

@Composable
private fun scoredWords(day: StatsDay): String =
    stringResource(R.string.stats_day_scored, day.percent, groupDigits(day.complete), groupDigits(day.due))

/** A day's shade: a line's grey at nothing, then from a wash of the accent to the accent itself. */
internal fun scoreFill(percent: Int, colors: HpColors): Color = if (percent <= 0) {
    colors.line
} else {
    mixColors(
        start = colors.background,
        stop = colors.accent,
        fraction = SHADE_FROM + percent * SHADE_PER_PERCENT,
    )
}

private fun dayFill(day: StatsDay, colors: HpColors): Color = when {
    day.kind == StatsDayKind.SCORED -> scoreFill(day.percent, colors)
    day.kind == StatsDayKind.NOTHING_DUE && !colors.isGlass -> colors.background
    else -> Color.Transparent
}

/** Near-black or white on a shade, whichever is easier to read. */
private fun dayInk(day: StatsDay, fill: Color, colors: HpColors): Color = when {
    day.kind == StatsDayKind.FUTURE -> colors.muted
    day.kind == StatsDayKind.BEFORE -> colors.muted.copy(alpha = FAINT_ALPHA)
    day.kind == StatsDayKind.NOTHING_DUE || day.percent <= 0 -> colors.ink
    else -> readableOn(fill)
}

private fun readableOn(fill: Color): Color {
    val light = fill.luminance() + CONTRAST_OFFSET
    val onDark = light / (HpColors.ToastBackground.luminance() + CONTRAST_OFFSET)
    val onWhite = (HpColors.PureWhite.luminance() + CONTRAST_OFFSET) / light
    return if (onDark >= onWhite) HpColors.ToastBackground else HpColors.PureWhite
}

@Composable
private fun daySpoken(day: StatsDay, today: LocalDate): String {
    val name = dayLabel(day.day, today)
    val what = when (day.kind) {
        StatsDayKind.BEFORE -> stringResource(R.string.stats_day_before)
        StatsDayKind.FUTURE -> stringResource(R.string.stats_day_future)
        StatsDayKind.NOTHING_DUE -> stringResource(R.string.stats_day_nothing)
        StatsDayKind.SCORED -> scoredWords(day)
    }
    val named = if (day.isToday) stringResource(R.string.stats_day_in_progress, name) else name
    return stringResource(R.string.stats_day_spoken, named, what)
}

/** The line under the calendar for the picked day, with the way to that day on Today. */
@Composable
private fun PickedDay(day: StatsDay, today: LocalDate, onOpenDay: (LocalDate) -> Unit) {
    val colors = HpTheme.colors
    val what = if (day.kind == StatsDayKind.SCORED) {
        stringResource(R.string.stats_picked_scored, day.percent, groupDigits(day.complete), groupDigits(day.due))
    } else {
        stringResource(R.string.stats_nothing_due)
    }
    val words = stringResource(R.string.stats_picked_line, what, dayLabel(day.day, today))
    val open = stringResource(R.string.stats_open_day)
    Box(Modifier.padding(top = 14.dp).fillMaxWidth().height(1.dp).background(colors.line))
    val button: @Composable () -> Unit = {
        HpPillButton(
            label = open,
            onClick = { onOpenDay(day.day) },
            reversed = true,
            minHeight = 44.dp,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        )
    }
    val line: @Composable (Modifier) -> Unit = { modifier ->
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            val swatch = RoundedCornerShape(4.dp)
            val edge = if (day.kind == StatsDayKind.SCORED) {
                Modifier
            } else {
                Modifier.border(1.5.dp, colors.lineStrong, swatch)
            }
            Box(Modifier.size(14.dp).background(dayFill(day, colors), swatch).then(edge))
            BasicText(
                text = words,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.ink),
                modifier = Modifier.padding(start = HpSpace.S),
            )
        }
    }
    if (isLargeText()) {
        Column(
            modifier = Modifier.padding(top = HpSpace.M),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            line(Modifier.fillMaxWidth())
            button()
        }
    } else {
        Row(
            modifier = Modifier.padding(top = HpSpace.M),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            line(Modifier.weight(1f))
            button()
        }
    }
}
