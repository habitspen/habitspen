package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpFoldHeading
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpRaisedButton
import com.habitspen.core.designsystem.controls.HpSurfaceButton
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.Group
import com.habitspen.core.model.HabitId
import com.habitspen.core.ui.download.DownloadPlaceholder
import com.habitspen.core.ui.download.DownloadShape
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.feature.tiles.R

/** Rows built with the first frame: enough for a tall screen. */
internal const val ROWS_AT_ONCE = 12

/** About how tall a Group's heading is, or the line of one without habits. */
private val OTHER_GUESS = 48.dp

/**
 * Up to here all rows are built in the end and stay, so scrolling builds nothing. A row names all its
 * Routines under each other: 512 habits in 128 Routines each would fill the memory of the A01.
 */
private const val MANY_ROWS = 320
private const val MANY_ROUTINE_NAMES = 1_024

/** The Habits segment: Group and Reorder, the habits in their Groups, then Archived. */
@Composable
internal fun HabitsPane(state: TilesUiState, onEvent: (TilesEvent) -> Unit, actions: TilesActions) {
    // Above Reorder, which takes the list's place, so Done comes back to the same rows.
    val near = rememberNearRows(atOnce = ROWS_AT_ONCE, keepsFarRows = remember(state.parts) { isLight(state.parts) })
    val isArriving = LocalSyncNews.current.arrivingRows != null
    if (isArriving && state.activeCount == 0 && state.archived.isEmpty()) {
        DownloadPlaceholder(DownloadShape.TILES_HABITS)
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        if (state.activeCount == 0) {
            EmptyHabits(allArchived = state.archived.isNotEmpty(), onAdd = actions.onNewHabit)
        } else {
            HabitsBar(state = state, onEvent = onEvent)
        }
        if (state.mode == TilesMode.REORDERING && state.canReorder) {
            ReorderList(state = state, onEvent = onEvent)
        } else if (state.activeCount > 0 || state.archived.isNotEmpty()) {
            HabitParts(state = state, near = near, onEvent = onEvent, onEdit = actions.onEditHabit)
        }
        ArchivedHabits(state = state, onEvent = onEvent, onOpen = actions.onOpenHistory)
    }
}

private fun isLight(parts: List<GroupPart>): Boolean = parts.sumOf { it.rows.size } <= MANY_ROWS &&
    parts.sumOf { part -> part.rows.sumOf { it.routineNames.size } } <= MANY_ROUTINE_NAMES

/** One thing in the list of habits. */
private sealed interface PaneItem {
    val key: String

    data class Heading(val group: Group, val folded: Boolean, val isFirst: Boolean) : PaneItem {
        override val key: String get() = groupKey(group.id)
    }

    data class Habit(val row: HabitRowState, val isFirst: Boolean) : PaneItem {
        override val key: String get() = habitKey(row.look.id)
    }

    data class NoHabits(val group: Group?) : PaneItem {
        override val key: String get() = "empty-${group?.id?.value.orEmpty()}"
    }
}

/** The habits in parts (G19), as one list: ungrouped ones first, then each Group under its heading. */
private fun paneItems(parts: List<GroupPart>): List<PaneItem> = buildList {
    parts.forEachIndexed { index, part ->
        if (part.group != null) add(PaneItem.Heading(part.group, folded = part.folded, isFirst = index == 0))
        if (part.group != null && part.folded) return@forEachIndexed
        part.rows.forEachIndexed { at, row -> add(PaneItem.Habit(row, isFirst = at == 0)) }
        if (part.rows.isEmpty()) add(PaneItem.NoHabits(part.group))
    }
}

/** With 310 habits the first look builds only what can be seen, so the tab opens without a pause. */
@Composable
private fun HabitParts(state: TilesUiState, near: NearRows, onEvent: (TilesEvent) -> Unit, onEdit: (String) -> Unit) {
    val items = remember(state.parts) { paneItems(state.parts) }
    val rowHeight = rowGuess()
    // Group mode changes every row: it starts with those that can be seen, too.
    val started = remember(near, state.mode) { near.also { it.restart() } }
    NearColumn(
        rows = items,
        near = started,
        keyOf = { it.key },
        guess = { if (it is PaneItem.Habit) rowHeight + HpSpace.M else OTHER_GUESS },
    ) { _, item ->
        when (item) {
            is PaneItem.Heading -> GroupHeading(
                group = item.group,
                folded = item.folded,
                mode = state.mode,
                onEvent = onEvent,
                modifier = Modifier.padding(top = if (item.isFirst) 0.dp else HpSpace.XS),
            )

            is PaneItem.Habit -> PaneRow(
                item = item,
                selected = state.isSelected(item.row.look.id),
                onEvent = onEvent,
                onEdit = onEdit,
            )

            is PaneItem.NoHabits -> EmptyGroup()
        }
    }
}

/** Whether Group mode has [habit] selected; null outside it. */
private fun TilesUiState.isSelected(habit: HabitId): Boolean? =
    if (mode == TilesMode.GROUPING) habit in selected else null

@Composable
private fun PaneRow(
    item: PaneItem.Habit,
    selected: Boolean?,
    onEvent: (TilesEvent) -> Unit,
    onEdit: (String) -> Unit,
) {
    val id = item.row.look.id
    HabitRow(
        row = item.row,
        selected = selected,
        onClick = { if (selected != null) onEvent(TilesEvent.Select(id)) else onEdit(id.value) },
        modifier = Modifier.padding(top = if (item.isFirst) 0.dp else HpSpace.M),
    )
}

@Composable
private fun EmptyGroup() {
    BasicText(
        text = stringResource(R.string.tiles_group_empty),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = HpTheme.colors.muted),
        modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
    )
}

/** A Group's name, which folds it; in Group mode also its pencil. */
@Composable
private fun GroupHeading(
    group: Group,
    folded: Boolean,
    mode: TilesMode,
    onEvent: (TilesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val edit = { onEvent(TilesEvent.EditGroup(group.id)) }
    HpFoldHeading(
        title = group.name,
        folded = folded,
        onToggle = { onEvent(TilesEvent.Fold(group.id)) },
        modifier = modifier.padding(horizontal = 6.dp),
        onEdit = edit.takeIf { mode == TilesMode.GROUPING },
    )
}

/** **Group** and **Reorder**, or while one of them is on its hint and **Done** (G20). */
// Reason: FlowRow is how these wrap onto a second line.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HabitsBar(state: TilesUiState, onEvent: (TilesEvent) -> Unit) {
    if (state.mode == TilesMode.BROWSE) {
        // Large text: the two buttons wrap onto two lines instead of running off the screen.
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = HpSpace.M),
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            BarButton(
                icon = HpHabitIcons.CHECKLIST,
                label = stringResource(R.string.tiles_group),
                description = stringResource(R.string.tiles_group_habits),
                onClick = { onEvent(TilesEvent.ToggleGrouping) },
            )
            if (state.canReorder) {
                BarButton(
                    icon = HpUiIcons.GRIP,
                    label = stringResource(R.string.tiles_reorder),
                    description = stringResource(R.string.tiles_reorder_habits),
                    onClick = { onEvent(TilesEvent.ToggleReorder) },
                )
            }
        }
    } else {
        ModeBar(state = state, onEvent = onEvent)
    }
}

@Composable
private fun ModeBar(state: TilesUiState, onEvent: (TilesEvent) -> Unit) {
    val grouping = state.mode == TilesMode.GROUPING
    val hint = when {
        grouping -> R.string.tiles_hint_group
        state.groupCount > 0 -> R.string.tiles_hint_reorder_groups
        else -> R.string.tiles_hint_reorder
    }
    val done = stringResource(if (grouping) R.string.tiles_done_grouping else R.string.tiles_done_reordering)
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(
            text = stringResource(hint),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = HpTheme.colors.muted,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
            modifier = Modifier.weight(1f),
        )
        HpRaisedButton(
            onClick = { onEvent(if (grouping) TilesEvent.ToggleGrouping else TilesEvent.ToggleReorder) },
            modifier = Modifier.describedAs(done),
        ) {
            val ink = HpTheme.colors.onSurfaceStrong
            HpIcon(icon = HpUiIcons.CHECK, size = 20.dp, active = true, tint = ink)
            BasicText(
                text = stringResource(R.string.tiles_done),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = ink),
            )
        }
    }
}

@Composable
private fun BarButton(icon: HpIconName, label: String, description: String, onClick: () -> Unit) {
    HpSurfaceButton(onClick = onClick, modifier = Modifier.describedAs(description)) {
        val ink = HpTheme.colors.onSurfaceStrong
        HpIcon(icon = icon, size = 20.dp, tint = ink)
        val words = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = ink, lineHeightMultiple = 1.1f)
        BasicText(text = label, style = words)
    }
}

@Composable
private fun EmptyHabits(allArchived: Boolean, onAdd: () -> Unit) {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = if (allArchived) HpSpace.S else 0.dp)
            .hpSurface(colors = colors, cornerRadius = HpRadii.R22, color = colors.card)
            .hpInsideEdge()
            .padding(horizontal = 20.dp, vertical = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val title = if (allArchived) R.string.tiles_all_archived_title else R.string.tiles_no_habits_yet
        val body = if (allArchived) R.string.tiles_all_archived_body else R.string.tiles_empty_body
        BasicText(
            text = stringResource(title),
            style = HpType.display(
                sizeSp = 20f,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                lineHeightMultiple = HpType.INHERITED_LINE,
            ),
        )
        BasicText(
            text = stringResource(body),
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Medium,
                color = colors.muted,
                lineHeightMultiple = 1.4f,
            ).copy(textAlign = TextAlign.Center),
            modifier = Modifier.padding(top = HpSpace.S, bottom = HpSpace.L),
        )
        HpPillButton(
            label = stringResource(R.string.tiles_habit_new_title),
            onClick = onAdd,
            primary = false,
            reversed = true,
            compact = true,
            leadingIcon = HpUiIcons.PLUS,
        )
    }
}
