package com.habitspen.feature.stats

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.dayMonthYearLong
import com.habitspen.core.ui.download.DownloadBanner
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.DownloadTitle
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.feature.stats.calendar.StatsCalendarCard
import com.habitspen.feature.stats.completion.AllArchived
import com.habitspen.feature.stats.completion.CompletionHeading
import com.habitspen.feature.stats.completion.HabitCompletion
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.mood.MoodCard
import com.habitspen.feature.stats.page.CARD_RADIUS
import com.habitspen.feature.stats.page.cardSlice
import com.habitspen.feature.stats.tiles.StatTiles
import com.habitspen.feature.stats.trend.TrendCard
import java.time.LocalDate

private val CARD_FOOT = 12.dp

/** The Stats tab: the header, the four tiles, the calendar and the three cards of a range. */
@Composable
internal fun StatsContent(state: StatsUiState, actions: StatsActions, bottomInset: Dp, modifier: Modifier = Modifier) {
    // The day read on the chart, let go by a tap anywhere else.
    var read by remember((state as? StatsUiState.Shown)?.range) { mutableStateOf<Int?>(null) }
    val arriving = LocalSyncNews.current.arrivingRows
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .hpSideInsets()
            // Keyed by the range: another range keeps the day being read in another box.
            .pointerInput((state as? StatsUiState.Shown)?.range) { detectTapGestures { read = null } },
        contentPadding = PaddingValues(
            start = HpSpace.TAB_PADDING,
            end = HpSpace.TAB_PADDING,
            top = HpSpace.TAB_TOP_PADDING,
            bottom = bottomInset,
        ),
    ) {
        when (state) {
            StatsUiState.Reading -> Unit

            is StatsUiState.Empty -> {
                item(key = "header") { Header(state.through) }
                // Figures of an account that isn't here yet would read as none at all.
                item(key = "empty") { if (arriving == null) NothingYet() else StatsArriving(arriving) }
            }

            is StatsUiState.Shown ->
                cards(state, actions, read = { read }, onRead = { read = it }, arriving = arriving)
        }
    }
}

private fun LazyListScope.cards(
    state: StatsUiState.Shown,
    actions: StatsActions,
    read: () -> Int?,
    onRead: (Int?) -> Unit,
    arriving: Int?,
) {
    item(key = "header") { Header(state.through) }
    if (arriving != null) {
        item(key = "arriving") {
            DownloadBanner(title = DownloadTitle.HISTORY, rows = arriving, modifier = Modifier.padding(top = HpSpace.L))
        }
    }
    item(key = "tiles") { StatTiles(state.tiles, Modifier.padding(top = HpSpace.L)) }
    item(key = "calendar") {
        StatsCalendarCard(
            calendar = state.calendar,
            today = state.through,
            onMonth = { actions.event(StatsEvent.ShowMonth(it)) },
            onPick = { actions.event(StatsEvent.PickDay(it)) },
            onOpenDay = actions.openDay,
            modifier = Modifier.padding(top = HpSpace.XL),
        )
    }
    item(key = "range") { TrendsHeading(state.range, actions.event) }
    item(key = "trend") {
        TrendCard(
            days = state.trend,
            today = state.through,
            read = read,
            onRead = onRead,
            modifier = Modifier.padding(top = HpSpace.L),
        )
    }
    completion(state, actions)
    state.moods?.let { moods ->
        item(key = "mood") { MoodCard(moods, state.range.days, Modifier.padding(top = HpSpace.L)) }
    }
}

@Composable
private fun StatsArriving(rows: Int) {
    Column(modifier = Modifier.padding(top = HpSpace.L)) {
        DownloadBanner(title = DownloadTitle.STATS, rows = rows, modifier = Modifier.padding(bottom = HpSpace.L))
        DownloadPlaceholder(DownloadShape.STATS)
    }
}

/** **Completion by habit**: one card, with each habit an item of its own so that hundreds stay quick. */
private fun LazyListScope.completion(state: StatsUiState.Shown, actions: StatsActions) {
    item(key = "completion") {
        val colors = HpTheme.colors
        Box(Modifier.padding(top = HpSpace.L).fillMaxWidth().cardSlice(colors, isFirst = true, isLast = false)) {
            CompletionHeading(state.range.days)
        }
    }
    if (state.completion.isEmpty()) {
        item(key = "archived") {
            Box(Modifier.fillMaxWidth().cardSlice(HpTheme.colors, isFirst = false, isLast = true)) {
                AllArchived(onManage = actions.manageHabits, modifier = Modifier.padding(bottom = CARD_FOOT))
            }
        }
    }
    itemsIndexed(state.completion, key = { _, row -> "habit ${row.id}" }) { index, row ->
        // The last line draws the card's foot too: a slice of the foot alone is too low for the corners.
        val isLast = index == state.completion.lastIndex
        Box(Modifier.fillMaxWidth().cardSlice(HpTheme.colors, isFirst = false, isLast = isLast)) {
            HabitCompletion(
                row = row,
                hasLine = index > 0,
                onOpen = { actions.openHabit(row.id) },
                modifier = Modifier.padding(bottom = if (isLast) CARD_FOOT else 0.dp),
            )
        }
    }
}

@Composable
private fun Header(through: LocalDate) {
    HpTabHeader(
        title = { HpPageTitle(title = stringResource(R.string.stats_title)) },
        subtitle = {
            BasicText(
                text = stringResource(R.string.stats_through, dayMonthYearLong(through)),
                style = HpType.body(sizeSp = 15f, color = HpTheme.colors.muted, lineHeightMultiple = 1.35f),
            )
        },
    )
}

@Composable
private fun NothingYet() {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier
            .padding(top = HpSpace.L)
            .fillMaxWidth()
            .hpSurface(colors, CARD_RADIUS, colors.card)
            .hpInsideEdge()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = stringResource(R.string.stats_empty_title),
            style = HpType.heading(sizeSp = 22f, color = colors.ink).copy(textAlign = TextAlign.Center),
        )
        BasicText(
            text = stringResource(R.string.stats_empty_line),
            style = HpType.body(sizeSp = 15f, color = colors.muted, textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun TrendsHeading(range: StatsRange, onEvent: (StatsEvent) -> Unit) {
    Column(modifier = Modifier.padding(top = HpSpace.XL)) {
        BasicText(
            text = stringResource(R.string.stats_trends),
            style = HpType.heading(sizeSp = 22f, color = HpTheme.colors.ink, letterSpacingSp = -0.3f),
            modifier = Modifier.padding(bottom = HpSpace.M),
        )
        HpSegmented(
            options = StatsRange.entries.map { stringResource(R.string.stats_range_days, it.days) },
            selectedIndex = range.ordinal,
            onSelect = { onEvent(StatsEvent.PickRange(StatsRange.entries[it])) },
        )
    }
}
