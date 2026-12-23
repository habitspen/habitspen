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
import androidx.compose.runtime.key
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
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.Group
import com.habitspen.feature.tiles.R

/** The Habits segment: Group and Reorder, the habits in their Groups, then Archived. */
@Composable
internal fun HabitsPane(state: TilesUiState, onEvent: (TilesEvent) -> Unit, actions: TilesActions) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (state.activeCount == 0) {
            EmptyHabits(allArchived = state.archived.isNotEmpty(), onAdd = actions.onNewHabit)
        } else {
            HabitsBar(state = state, onEvent = onEvent)
        }
        if (state.mode == TilesMode.REORDERING && state.canReorder) {
            ReorderList(state = state, onEvent = onEvent)
        } else if (state.activeCount > 0 || state.archived.isNotEmpty()) {
            HabitParts(state = state, onEvent = onEvent, onEdit = actions.onEditHabit)
        }
        ArchivedHabits(state = state, onEvent = onEvent, onOpen = actions.onOpenHistory)
    }
}

/** The habits in parts (G19): ungrouped ones first, then each Group under its heading. */
@Composable
private fun HabitParts(state: TilesUiState, onEvent: (TilesEvent) -> Unit, onEdit: (String) -> Unit) {
    state.parts.forEachIndexed { index, part ->
        val group = part.group
        key(group?.id?.value) {
            if (group == null) {
                PartRows(part = part, state = state, onEvent = onEvent, onEdit = onEdit)
            } else {
                Column(modifier = Modifier.fillMaxWidth().padding(top = if (index > 0) HpSpace.XS else 0.dp)) {
                    GroupHeading(group = group, folded = part.folded, mode = state.mode, onEvent = onEvent)
                    if (!part.folded) PartRows(part = part, state = state, onEvent = onEvent, onEdit = onEdit)
                }
            }
        }
    }
}

/** A Group's name, which folds it; in Group mode also its pencil. */
@Composable
private fun GroupHeading(group: Group, folded: Boolean, mode: TilesMode, onEvent: (TilesEvent) -> Unit) {
    val edit = { onEvent(TilesEvent.EditGroup(group.id)) }
    HpFoldHeading(
        title = group.name,
        folded = folded,
        onToggle = { onEvent(TilesEvent.Fold(group.id)) },
        modifier = Modifier.padding(horizontal = 6.dp),
        onEdit = edit.takeIf { mode == TilesMode.GROUPING },
    )
}

@Composable
private fun PartRows(part: GroupPart, state: TilesUiState, onEvent: (TilesEvent) -> Unit, onEdit: (String) -> Unit) {
    if (part.rows.isEmpty()) {
        BasicText(
            text = stringResource(R.string.tiles_group_empty),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = HpTheme.colors.muted),
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp),
        )
        return
    }
    val grouping = state.mode == TilesMode.GROUPING
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        for (row in part.rows) {
            val id = row.look.id
            key(id.value) {
                HabitRow(
                    row = row,
                    selected = if (grouping) id in state.selected else null,
                    onClick = { if (grouping) onEvent(TilesEvent.Select(id)) else onEdit(id.value) },
                )
            }
        }
    }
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
        BasicText(text = label, style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = ink))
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
