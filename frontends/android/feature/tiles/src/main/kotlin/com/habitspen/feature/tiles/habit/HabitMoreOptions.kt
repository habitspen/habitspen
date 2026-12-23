package com.habitspen.feature.tiles.habit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpMoreOptions
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.controls.HpWeightBars
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.limits.MAX_DESCRIPTION
import com.habitspen.core.domain.limits.SOFT_MAX_DESCRIPTION
import com.habitspen.core.model.Importance
import com.habitspen.core.model.Routine
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.weightHint
import com.habitspen.core.ui.weightLabel
import com.habitspen.feature.tiles.R
import com.habitspen.feature.tiles.editor.SwitchCard

/** Description, importance, Group, Routines and reminder, folded away. */
@Composable
internal fun HabitMoreOptions(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit) {
    val draft = state.draft
    val picked = state.routines.filter { it.id.value in draft.routineIds }
    HpMoreOptions(
        expanded = state.moreOpen,
        onToggle = { onEvent(HabitEditorEvent.ToggleMore) },
        summary = moreSummary(state, picked),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(HpSpace.XL)) {
            DescriptionSection(draft = draft, onEvent = onEvent)
            ImportanceSection(draft = draft, onEvent = onEvent)
            GroupSection(state = state, onEvent = onEvent)
            RoutineSection(state = state, onEvent = onEvent)
            ReminderSection(draft = draft, routineRings = picked.any { it.rings() }, onEvent = onEvent)
        }
    }
}

private fun Routine.rings(): Boolean = time != null && ringDays != WeekdayMask.NONE

/** What is set under the fold, in one line. */
@Composable
private fun moreSummary(state: HabitEditorState, picked: List<Routine>): String {
    val draft = state.draft
    val time = draft.reminderTime
    return listOfNotNull(
        stringResource(R.string.tiles_importance_of, weightLabel(draft.importance)),
        draft.newGroup ?: state.groups.firstOrNull { it.id.value == draft.groupId }?.name,
        if (picked.isEmpty()) stringResource(R.string.tiles_no_routine) else picked.joinToString(", ") { it.name },
        if (time == null) {
            stringResource(R.string.tiles_no_reminder)
        } else {
            stringResource(R.string.tiles_reminder_at, clockText(time))
        },
        if (draft.description.trimWhiteSpace().isEmpty()) null else stringResource(R.string.tiles_note),
    ).joinToString(" · ")
}

@Composable
private fun DescriptionSection(draft: HabitDraft, onEvent: (HabitEditorEvent) -> Unit) {
    HpFormSection(
        title = stringResource(R.string.tiles_description),
        trailing = stringResource(R.string.tiles_count, draft.description.codePointLength(), SOFT_MAX_DESCRIPTION),
        trailingMuted = true,
    ) {
        HpNameInput(
            value = draft.description,
            onValueChange = { onEvent(HabitEditorEvent.Edit { copy(description = it) }) },
            softMax = SOFT_MAX_DESCRIPTION,
            hardMax = MAX_DESCRIPTION,
            placeholder = stringResource(R.string.tiles_description_placeholder),
        )
    }
}

@Composable
private fun ImportanceSection(draft: HabitDraft, onEvent: (HabitEditorEvent) -> Unit) {
    val colors = HpTheme.colors
    HpFormSection(title = stringResource(R.string.tiles_importance), hint = weightHint(draft.importance)) {
        HpSegmented(
            options = Importance.entries.map { weightLabel(it) },
            selectedIndex = draft.importance.ordinal,
            onSelect = { index -> onEvent(HabitEditorEvent.Edit { copy(importance = Importance.entries[index]) }) },
            leading = { index, selected ->
                // The word beside them says it; TalkBack reads that once.
                Box(modifier = Modifier.clearAndSetSemantics {}) {
                    HpWeightBars(
                        importance = Importance.entries[index],
                        activeColor = if (selected) colors.ink else colors.offSurface,
                    )
                }
            },
        )
    }
}

// Reason: FlowRow is how chips wrap onto a second line.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupSection(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit) {
    val draft = state.draft
    HpFormSection(title = stringResource(R.string.tiles_group)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            GroupChip(
                label = stringResource(R.string.tiles_no_group),
                selected = draft.groupId == null && draft.newGroup == null,
                onClick = { onEvent(HabitEditorEvent.Edit { copy(groupId = null, newGroup = null) }) },
            )
            for (group in state.groups) {
                GroupChip(
                    label = group.name,
                    selected = draft.groupId == group.id.value,
                    onClick = { onEvent(HabitEditorEvent.Edit { copy(groupId = group.id.value, newGroup = null) }) },
                )
            }
            draft.newGroup?.let { GroupChip(label = it, selected = true, onClick = {}) }
            GroupChip(
                label = stringResource(R.string.tiles_group_new_title),
                selected = false,
                icon = HpUiIcons.PLUS,
                onClick = { onEvent(HabitEditorEvent.AskNewGroup) },
            )
        }
    }
}

// Reason: FlowRow is how chips wrap onto a second line.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoutineSection(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit) {
    val draft = state.draft
    val ringing = state.routines.filter { it.id.value in draft.routineIds && it.rings() }
    val separator = stringResource(R.string.tiles_and)
    val parts = ringing.map { routine ->
        val time = routine.time
        if (time == null) {
            routine.name
        } else {
            stringResource(R.string.tiles_routine_at, routine.name, clockText(time.start))
        }
    }
    HpFormSection(
        title = stringResource(R.string.tiles_routines),
        hint = when {
            state.routines.isEmpty() -> stringResource(R.string.tiles_no_routines)
            parts.isNotEmpty() -> stringResource(R.string.tiles_reminded_with, parts.joinToString(separator))
            else -> null
        },
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            for (routine in state.routines) {
                val id = routine.id.value
                RoutineChip(
                    routine = routine,
                    selected = id in draft.routineIds,
                    onClick = {
                        onEvent(
                            HabitEditorEvent.Edit {
                                copy(routineIds = if (id in routineIds) routineIds - id else routineIds + id)
                            },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun ReminderSection(draft: HabitDraft, routineRings: Boolean, onEvent: (HabitEditorEvent) -> Unit) {
    val time = draft.reminderTime
    HpFormSection(title = stringResource(R.string.tiles_reminder)) {
        SwitchCard(
            icon = HpUiIcons.BELL,
            title = stringResource(R.string.tiles_own_reminder),
            subtitle = when {
                time != null -> stringResource(R.string.tiles_reminder_on_days, clockText(time))
                routineRings -> stringResource(R.string.tiles_reminder_off_routine)
                else -> stringResource(R.string.tiles_off)
            },
            checked = draft.reminder,
            onCheckedChange = { on -> onEvent(HabitEditorEvent.Edit { copy(reminder = on) }) },
        ) {
            HpTimeStepper(
                minutesOfDay = draft.reminderMinute,
                onChange = { minute -> onEvent(HabitEditorEvent.Edit { copy(reminderMinute = minute) }) },
                large = false,
            )
        }
    }
}
