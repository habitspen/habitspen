package com.habitspen.feature.journal.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.ui.download.DownloadBanner
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.DownloadTitle
import com.habitspen.feature.journal.R

private const val HEADER_KIND = "day"
private const val ENTRY_KIND = "entry"

private const val ARRIVING = "arriving"

/** How far down the list the tenth entry is, or null with ten entries or fewer. */
internal fun tenthEntryPlace(days: List<JournalDay>): Int? {
    var place = 0
    var entries = 0
    var tenth: Int? = null
    for (day in days) {
        place++
        repeat(day.entries.size) {
            entries++
            if (entries == SHOWS_JUMP_PAST) tenth = place
            place++
        }
    }
    return tenth?.takeIf { entries > SHOWS_JUMP_PAST }
}

private const val SHOWS_JUMP_PAST = 10

/** The entries, day by day; only what is on screen is composed. */
@Composable
internal fun JournalEntries(
    days: List<JournalDay>,
    list: LazyListState,
    bottomPadding: Dp,
    onOpen: (JournalEntryId) -> Unit,
    modifier: Modifier = Modifier,
    arriving: Int? = null,
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(
            start = HpSpace.TAB_PADDING,
            top = HpSpace.M,
            end = HpSpace.TAB_PADDING,
            bottom = bottomPadding,
        ),
    ) {
        if (arriving != null) item(key = ARRIVING) { ArrivingBanner(arriving) }
        days.forEachIndexed { number, day ->
            dayHeader(day = day, isFirst = number == 0)
            entryRows(day = day, onOpen = onOpen)
        }
    }
}

/** What stands in the list's place while a new phone has none of the account's entries yet. */
@Composable
internal fun JournalArriving(rows: Int) {
    Column(modifier = Modifier.padding(horizontal = HpSpace.TAB_PADDING).padding(top = HpSpace.M)) {
        ArrivingBanner(rows)
        DownloadPlaceholder(DownloadShape.JOURNAL)
    }
}

@Composable
private fun ArrivingBanner(rows: Int) {
    DownloadBanner(title = DownloadTitle.JOURNAL, rows = rows, modifier = Modifier.padding(bottom = HpSpace.L))
}

private fun LazyListScope.dayHeader(day: JournalDay, isFirst: Boolean) {
    item(key = day.day.toString(), contentType = HEADER_KIND) {
        DayHeader(day = day, modifier = Modifier.padding(top = if (isFirst) 0.dp else HpSpace.XL))
    }
}

private fun LazyListScope.entryRows(day: JournalDay, onOpen: (JournalEntryId) -> Unit) {
    val entries = day.entries
    items(
        count = entries.size,
        key = { entries[it].id.value },
        contentType = { ENTRY_KIND },
    ) { place ->
        val entry = entries[place]
        Column {
            if (place > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(HpTheme.colors.line))
            EntryRow(entry = entry, onClick = { onOpen(entry.id) })
        }
    }
}

/** "Today" and what the day reached, each with half of the line, as today's app sets them. */
@Composable
private fun DayHeader(day: JournalDay, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Row(modifier = modifier.fillMaxWidth().padding(bottom = HpSpace.M)) {
        BasicText(
            text = day.label,
            modifier = Modifier.weight(1f).alignByBaseline().semantics { heading() },
            style = HpType.display(
                sizeSp = 19f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
        val done = day.done
        BasicText(
            text = done?.let { stringResource(R.string.journal_day_done, it.percent, "${it.complete}", "${it.due}") }
                .orEmpty(),
            modifier = Modifier.weight(1f, fill = false).alignByBaseline().padding(start = HpSpace.S),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Medium,
                color = colors.muted,
                tabular = true,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
    }
}

/** *Your journal is empty* or *No matches*, with the one thing to do about it. */
@Composable
internal fun EmptyJournal(emptiness: Emptiness, onWrite: () -> Unit, onClear: () -> Unit) {
    val noMatches = emptiness == Emptiness.NO_MATCHES
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = HpSpace.TAB_PADDING + HpSpace.XL)
            // Above it, what a list of entries keeps clear: the header's line and the list's own top.
            .padding(top = 48.dp + HpSpace.M + 1.dp, bottom = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        BasicText(
            text = stringResource(if (noMatches) R.string.journal_no_matches else R.string.journal_empty),
            style = HpType.body(
                sizeSp = 15f,
                weight = FontWeight.Medium,
                color = HpTheme.colors.muted,
                lineHeightMultiple = 1.4f,
                textAlign = TextAlign.Center,
            ),
        )
        HpPillButton(
            label = stringResource(if (noMatches) R.string.journal_clear_filters else R.string.journal_new_entry),
            onClick = if (noMatches) onClear else onWrite,
            reversed = true,
            leadingIcon = if (noMatches) null else HpUiIcons.PEN,
        )
    }
}
