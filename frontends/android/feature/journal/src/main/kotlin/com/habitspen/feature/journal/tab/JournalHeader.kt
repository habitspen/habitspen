package com.habitspen.feature.journal.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.JournalLink
import com.habitspen.core.ui.ScaleDown
import com.habitspen.core.ui.journal.moodName
import com.habitspen.feature.journal.R

private const val TITLE_PRESSED = 0.97f
private const val CIRCLE_PRESSED = 0.92f
private val CIRCLE = 44.dp

/** The journal in view, the two circles, the count, the search pill and the active filters. */
@Composable
internal fun JournalHeader(state: JournalUiState, onEvent: (JournalEvent) -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = HpSpace.TAB_PADDING,
                top = HpSpace.TAB_TOP_PADDING,
                end = HpSpace.TAB_PADDING,
                bottom = HpSpace.M,
            ),
    ) {
        TitleRow(state = state, onEvent = onEvent)
        SearchReveal(search = state.search, onEvent = onEvent)
        if (state.narrows) FilterChips(filters = state.filters, onEvent = onEvent)
    }
}

@Composable
private fun TitleRow(state: JournalUiState, onEvent: (JournalEvent) -> Unit) {
    val all = stringResource(R.string.journal_all)
    val scope = state.journalName ?: all
    val title = state.journalName?.let { stringResource(R.string.journal_title_named, it) }
        ?: stringResource(R.string.journal_title)
    HpTabHeader(
        title = { Switcher(title = title, scope = scope, onClick = { onEvent(JournalEvent.OpenJournals) }) },
        trailing = {
            Spacer(Modifier.width(10.dp))
            HeaderCircle(
                icon = HpUiIcons.SEARCH,
                label = stringResource(R.string.journal_search_entries),
                isActive = state.isSearching,
                onClick = {
                    onEvent(if (state.search.open) JournalEvent.CloseSearch else JournalEvent.OpenSearch)
                },
            )
            Spacer(Modifier.width(HpSpace.S))
            HeaderCircle(
                icon = HpUiIcons.FILTER,
                label = stringResource(R.string.journal_filter_entries),
                isActive = state.isFiltered,
                onClick = { onEvent(JournalEvent.OpenFilter) },
            )
        },
        subtitle = {
            // Nothing is said about entries that haven't been read yet.
            val line = if (state.isReading) {
                ""
            } else {
                pluralStringResource(id = R.plurals.journal_count_line, count = state.count, scope, state.count)
            }
            BasicText(
                text = line,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = HpTheme.colors.muted,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ).forName(line),
            )
        },
    )
}

/** The title and its chevron: a tap opens the Journals sheet. */
@Composable
private fun Switcher(title: String, scope: String, onClick: () -> Unit) {
    val spoken = stringResource(R.string.journal_switch, scope)
    Row(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick, pressedScale = TITLE_PRESSED),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ScaleDown(modifier = Modifier.weight(weight = 1f, fill = false)) {
            HpPageTitle(title = title, maxLines = 1)
        }
        Spacer(Modifier.width(HpSpace.S))
        HpIcon(icon = HpUiIcons.DOWN, modifier = Modifier.padding(top = HpSpace.XS), size = 22.dp)
    }
}

/** A round button of the header, filled while what it opens is in use. */
@Composable
private fun HeaderCircle(icon: HpIconName, label: String, isActive: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val ground = if (isActive) {
        Modifier.background(color = colors.reverse, shape = CircleShape)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = CIRCLE / 2)
    }
    Box(
        modifier = Modifier
            .semantics {
                contentDescription = label
                selected = isActive
            }
            .hpPress(onClick = onClick, pressedScale = CIRCLE_PRESSED, minTapSize = CIRCLE),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(CIRCLE).then(ground), contentAlignment = Alignment.Center) {
            HpIcon(icon = icon, size = 20.dp, tint = if (isActive) colors.reverseInk else colors.onSurfaceStrong)
        }
    }
}

/** One chip per filter, and **Clear**, which takes the search words away too. */
@Composable
private fun FilterChips(filters: List<ActiveFilter>, onEvent: (JournalEvent) -> Unit) {
    FlowRow(
        modifier = Modifier.padding(top = HpSpace.M),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        for (filter in filters) {
            FilterChip(label = filterName(filter), onRemove = { onEvent(JournalEvent.RemoveFilter(filter)) })
        }
        ClearChip(onClick = { onEvent(JournalEvent.ClearAll) })
    }
}

@Composable
private fun filterName(filter: ActiveFilter): String = when (filter) {
    is ActiveFilter.OfMood -> moodName(filter.mood)

    is ActiveFilter.OfLink -> filter.name ?: stringResource(
        if (filter.link is JournalLink.ToHabit) {
            R.string.journal_habit_fallback
        } else {
            R.string.journal_routine_fallback
        },
    )

    is ActiveFilter.OfTag -> stringResource(R.string.journal_tag, filter.tag)
}

@Composable
private fun FilterChip(label: String, onRemove: () -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.journal_remove_filter, label)
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .background(color = colors.reverse, shape = CircleShape)
                .defaultMinSize(minHeight = 36.dp)
                .padding(horizontal = 13.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = label,
                modifier = Modifier.weight(weight = 1f, fill = false),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.reverseInk)
                    .forName(label),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(6.dp))
            HpIcon(icon = HpUiIcons.CLOSE, size = 14.dp, tint = colors.reverseInk)
        }
    }
}

@Composable
private fun ClearChip(onClick: () -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.journal_clear_all)
    Box(
        modifier = Modifier
            .semantics(mergeDescendants = true) { contentDescription = spoken }
            .hpPress(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .hpSurface(colors = colors, cornerRadius = HpRadii.FULL)
                .defaultMinSize(minHeight = 36.dp)
                .hpInsideEdge()
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = stringResource(R.string.journal_clear),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.onSurfaceStrong),
            )
        }
    }
}
