package com.habitspen.feature.today.header

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCelebrationRing
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSlidePager
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.MONTH_SHORT
import com.habitspen.core.model.weekdayIndex
import com.habitspen.core.ui.ScaleDown
import com.habitspen.core.ui.week.CalendarDays
import com.habitspen.core.ui.week.MonthCalendar
import com.habitspen.core.ui.week.WeekStrip
import com.habitspen.feature.today.R
import com.habitspen.feature.today.TodayEvent
import com.habitspen.feature.today.TodayUiState
import com.habitspen.feature.today.blankWeek
import com.habitspen.feature.today.mondayOf
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

/** A week belongs to the month its Thursday is in. */
private const val THURSDAY = 3L
private const val TITLE_OUT_MS = 170
private const val TITLE_IN_DELAY_MS = 136
private const val TITLE_IN_MS = 204
private const val BIG_TEXT = 1.35f

/** The calendar's month outlives a turned phone. */
private val MONTHS = Saver<YearMonth, String>(save = { it.toString() }, restore = { YearMonth.parse(it) })
private val TINY_SCREEN = 320.dp
private val NARROW_SCREEN = 380.dp

/** The month, the calendar, the ring, and the week under them (`today_week_header.dart`). */
@Composable
internal fun TodayHeader(state: TodayUiState, onEvent: (TodayEvent) -> Unit, modifier: Modifier = Modifier) {
    val haptics = HpTheme.haptics
    val motion = HpTheme.motion
    val unfold = rememberUnfold()
    val monday = state.weeks.shown
    val browsing = monday != mondayOf(state.day)
    val monthDay = if (browsing) monday.plusDays(THURSDAY) else state.day
    val headerMonth = YearMonth.from(monthDay)
    // While it is closed the calendar follows the header, so it opens on the month that is shown.
    var month by rememberSaveable(headerMonth, stateSaver = MONTHS) { mutableStateOf(headerMonth) }
    val pick = { day: LocalDate ->
        haptics.light()
        onEvent(TodayEvent.PickDay(day))
    }
    Column(modifier = modifier.fillMaxWidth()) {
        HeaderRow(
            state = state,
            month = headerMonth,
            isCalendarOpen = unfold.isOpen,
            onToggleCalendar = {
                if (!unfold.isOpen) month = YearMonth.from(state.day)
                unfold.toggle(motion)
            },
            onBackToToday = {
                month = YearMonth.from(state.today)
                onEvent(TodayEvent.BackToToday)
            },
        )
        Spacer(modifier = Modifier.height(16.dp))
        UnfoldBox(
            unfold = unfold,
            strip = { Weeks(state = state, onEvent = onEvent, onPick = pick) },
            calendar = {
                MonthCalendar(
                    month = month,
                    days = CalendarDays(
                        today = state.today,
                        selected = state.day,
                        earliest = state.weeks.earliestMonth,
                    ),
                    onMonth = { month = it },
                    onPick = pick,
                )
            },
        )
        if (state.isFuture) FutureBanner()
    }
}

@Composable
private fun HeaderRow(
    state: TodayUiState,
    month: YearMonth,
    isCalendarOpen: Boolean,
    onToggleCalendar: () -> Unit,
    onBackToToday: () -> Unit,
) {
    val density = LocalDensity.current
    val screen = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val isAway = !state.isToday || state.weeks.shown != mondayOf(state.today)
    val pillBelow = isAway && (screen < TINY_SCREEN || density.fontScale > BIG_TEXT)
    val pill = @Composable { BackToToday(screen = screen, onClick = onBackToToday) }
    HpTabHeader(
        title = { ScaleDown { MonthTitle(month) } },
        trailing = {
            Spacer(modifier = Modifier.width(8.dp))
            if (isAway && !pillBelow) {
                pill()
                Spacer(modifier = Modifier.width(4.dp))
            }
            HpCircleButton(
                icon = HpUiIcons.CALENDAR_MONTH,
                contentDescription = stringResource(
                    if (isCalendarOpen) R.string.today_calendar_close_cd else R.string.today_calendar_open_cd,
                ),
                onClick = onToggleCalendar,
                diameter = 44.dp,
                iconSize = 21.dp,
                raised = true,
                active = isCalendarOpen,
                haptic = null,
            )
            Spacer(modifier = Modifier.width(8.dp))
            HpCelebrationRing(
                score = state.score.score,
                spoken = ringSpoken(state),
                perfect = state.score.perfect && state.isToday,
                celebration = state.score.celebration,
            )
        },
    )
    if (pillBelow) {
        Spacer(modifier = Modifier.height(6.dp))
        pill()
    }
}

@Composable
private fun BackToToday(screen: Dp, onClick: () -> Unit) {
    HpPillButton(
        label = stringResource(R.string.today_back),
        onClick = onClick,
        reversed = true,
        haptic = null,
        minHeight = 36.dp,
        contentPadding = PaddingValues(
            horizontal = if (screen < NARROW_SCREEN) 12.dp else 14.dp,
            vertical = 6.dp,
        ),
        spoken = stringResource(R.string.today_back_cd),
    )
}

@Composable
private fun ringSpoken(state: TodayUiState): String {
    val score = state.score.score
    val base = when {
        state.isFuture -> stringResource(R.string.today_ring_future)
        score == null -> stringResource(R.string.today_ring_none)
        else -> stringResource(R.string.today_ring_score, score.roundToInt().toString())
    }
    if (!state.isToday || !state.score.perfect) return base
    val perfect = stringResource(R.string.today_ring_perfect, base)
    val streak = state.score.streak
    if (streak <= 0) return perfect
    return pluralStringResource(id = R.plurals.today_ring_streak, count = streak, perfect, streak)
}

/** The short month name; a new one rises in after the old one has gone, or falls in going back. */
@Composable
private fun MonthTitle(month: YearMonth) {
    val motion = HpTheme.motion
    val rise = with(LocalDensity.current) { 14.dp.roundToPx() }
    AnimatedContent(
        targetState = month,
        transitionSpec = { rolling(motion = motion, rise = rise) },
        contentAlignment = Alignment.CenterStart,
        label = "MonthTitle",
    ) { shown ->
        val name = MONTH_SHORT[shown.monthValue - 1] + "."
        HpPageTitle(title = name, maxLines = 1)
    }
}

private fun AnimatedContentTransitionScope<YearMonth>.rolling(motion: HpMotion, rise: Int): ContentTransform {
    val way = if (targetState > initialState) rise else -rise
    val enter = fadeIn(motion.motionTween(TITLE_IN_MS, HpEasing.EaseSlide, TITLE_IN_DELAY_MS)) +
        slideInVertically(motion.motionTween(TITLE_IN_MS, HpEasing.EaseSlide, TITLE_IN_DELAY_MS)) { way }
    val exit = fadeOut(motion.motionTween(TITLE_OUT_MS, HpEasing.EaseIn)) +
        slideOutVertically(motion.motionTween(TITLE_OUT_MS, HpEasing.EaseIn)) { -way }
    return enter togetherWith exit
}

@Composable
private fun Weeks(state: TodayUiState, onEvent: (TodayEvent) -> Unit, onPick: (LocalDate) -> Unit) {
    val weeks = state.weeks
    val pickedWeek = mondayOf(state.day)
    HpSlidePager(
        current = weeks.shown,
        prev = { monday -> monday.minusWeeks(1).takeIf { it >= weeks.first } },
        next = { monday -> monday.plusWeeks(1).takeIf { it <= weeks.last } },
        compare = { a, b -> a.compareTo(b) },
        onSettled = { onEvent(TodayEvent.ShowWeek(it)) },
        // Only the way back to today slides; a day picked in the calendar is simply there.
        glideChanges = state.isToday,
        prevActionLabel = stringResource(com.habitspen.core.ui.R.string.ui_week_previous),
        nextActionLabel = stringResource(com.habitspen.core.ui.R.string.ui_week_next),
    ) { monday ->
        WeekStrip(
            days = weeks.days[monday] ?: blankWeek(monday = monday, today = state.today),
            selectedIndex = if (monday == pickedWeek) state.day.weekdayIndex else -1,
            onPick = onPick,
        )
    }
}

@Composable
private fun FutureBanner() {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(14.dp)
    BasicText(
        text = stringResource(R.string.today_future_banner),
        modifier = Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpInsideEdge()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        style = HpType.body(
            sizeSp = 14f,
            weight = FontWeight.SemiBold,
            color = colors.muted,
            lineHeightMultiple = HpType.INHERITED_LINE,
        ),
    )
}
