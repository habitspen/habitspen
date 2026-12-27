package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpConfirmCard
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpIconPicker
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.controls.paletteName
import com.habitspen.core.designsystem.icons.HpIconCatalogEntry
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.data.routineIconEntries
import com.habitspen.core.designsystem.icons.resolveRoutineIconName
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.limits.MAX_ROUTINE_NAME
import com.habitspen.core.domain.limits.SOFT_MAX_ROUTINE_NAME
import com.habitspen.core.domain.routine.autoRoutineIcon
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.codePointLength
import com.habitspen.core.ui.GuardSheet
import com.habitspen.core.ui.clockText
import com.habitspen.feature.tiles.R
import com.habitspen.feature.tiles.editor.AskPermission
import com.habitspen.feature.tiles.editor.DeleteButton
import com.habitspen.feature.tiles.editor.EditorDivider
import com.habitspen.feature.tiles.editor.EditorError
import com.habitspen.feature.tiles.editor.EditorSheet
import com.habitspen.feature.tiles.editor.SwitchCard
import com.habitspen.feature.tiles.editor.bleed
import com.habitspen.feature.tiles.editor.saveProblemText
import com.habitspen.feature.tiles.navigation.EditorOutcome
import java.time.LocalTime

private const val MINUTES_PER_HOUR = 60

@Composable
internal fun RoutineEditorScreen(
    viewModel: RoutineEditorViewModel,
    onDone: (EditorOutcome) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val outcome = state.outcome
    if (outcome != null) {
        LaunchedEffect(outcome) {
            onDone(outcome)
            viewModel.onEvent(RoutineEditorEvent.OutcomeHandled)
        }
    }
    AskPermission(
        step = state.permission,
        onShown = { viewModel.onEvent(RoutineEditorEvent.PermissionShown) },
        onAnswered = { viewModel.onEvent(RoutineEditorEvent.PermissionAnswered(it)) },
    )
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { viewModel.onEvent(RoutineEditorEvent.Paused) }
    RoutineEditorContent(state = state, onEvent = viewModel::onEvent, modifier = modifier)
}

/** The Routine editor (E-10 to E-18, stage-b-screens.md §6). */
@Composable
internal fun RoutineEditorContent(
    state: RoutineEditorState,
    onEvent: (RoutineEditorEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    GuardSheet(
        canClose = !state.dirty && state.overlay == RoutineOverlay.NONE,
        onCloseBlocked = { onEvent(RoutineEditorEvent.Close) },
    )
    EditorSheet(
        title = stringResource(
            if (state.isNew) R.string.tiles_routine_new_title else R.string.tiles_routine_edit_title,
        ),
        saveLabel = stringResource(if (state.isNew) R.string.tiles_add else R.string.tiles_save),
        canSave = state.canSave,
        onSave = { onEvent(RoutineEditorEvent.Save) },
        onCancel = { onEvent(RoutineEditorEvent.Close) },
        modifier = modifier,
        overlay = { RoutineOverlays(state = state, onEvent = onEvent) },
    ) {
        if (state.ready) {
            RoutineForm(state = state, onEvent = onEvent)
            if (!state.isNew) {
                // Closer together than the sections above, as in today's app.
                Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
                    EditorDivider()
                    DeleteButton(
                        label = stringResource(R.string.tiles_delete_routine),
                        onClick = { onEvent(RoutineEditorEvent.AskDelete) },
                    )
                }
            }
        }
    }
}

@Composable
private fun RoutineForm(state: RoutineEditorState, onEvent: (RoutineEditorEvent) -> Unit) {
    val draft = state.draft
    val edit = { change: RoutineDraft.() -> RoutineDraft -> onEvent(RoutineEditorEvent.Edit(change)) }
    val picked = state.habits.filter { it.id.value in draft.habitIds }

    RoutinePreview(draft = draft, picked = picked)
    state.problem?.let { EditorError(text = saveProblemText(it)) }
    HpFormSection(
        title = stringResource(R.string.tiles_name),
        trailing = stringResource(R.string.tiles_count, draft.name.codePointLength(), SOFT_MAX_ROUTINE_NAME),
        trailingMuted = true,
    ) {
        HpNameInput(
            value = draft.name,
            onValueChange = { edit { copy(name = it) } },
            softMax = SOFT_MAX_ROUTINE_NAME,
            hardMax = MAX_ROUTINE_NAME,
            placeholder = stringResource(R.string.tiles_routine_name_placeholder),
            large = true,
        )
    }
    StartTime(draft = draft, onEdit = edit)
    RoutineHabitPicker(
        habits = state.habits,
        picked = draft.habitIds,
        ringing = draft.ringing,
        onToggle = { id -> edit { copy(habitIds = if (id in habitIds) habitIds - id else habitIds + id) } },
    )
    RoutineLook(draft = draft, onEdit = edit)
    if (draft.hasTime) {
        RoutineRingOptions(
            draft = draft,
            expanded = state.moreOpen,
            playing = state.playing,
            onEvent = onEvent,
        )
    }
}

@Composable
private fun StartTime(draft: RoutineDraft, onEdit: (RoutineDraft.() -> RoutineDraft) -> Unit) {
    val start = LocalTime.of(draft.startMinute / MINUTES_PER_HOUR, draft.startMinute % MINUTES_PER_HOUR)
    HpFormSection(title = stringResource(R.string.tiles_time)) {
        SwitchCard(
            icon = HpUiIcons.CLOCK,
            title = stringResource(R.string.tiles_start_time),
            subtitle = if (draft.hasTime) clockText(start) else stringResource(R.string.tiles_off_no_reminder),
            checked = draft.hasTime,
            onCheckedChange = { on -> onEdit { withTime(on) } },
        ) {
            HpTimeStepper(
                minutesOfDay = draft.startMinute,
                onChange = { minute -> onEdit { copy(startMinute = minute) } },
                large = false,
            )
        }
    }
}

/** The icon and colour choices. */
@Composable
private fun RoutineLook(draft: RoutineDraft, onEdit: (RoutineDraft.() -> RoutineDraft) -> Unit) {
    val auto = autoRoutineIcon(draft.time?.start)
    HpIconPicker(
        selected = IconKey(draft.icon),
        onSelect = { key -> onEdit { copy(icon = key.wire) } },
        title = stringResource(R.string.tiles_icon),
        selectedColor = HabitColors.forPalette(draft.color.palette, HpTheme.colors.isDark).color,
        routineEntries = routineIconEntries,
        lead = HpIconCatalogEntry(
            key = IconKey.AUTOMATIC,
            icon = resolveRoutineIconName(auto),
            displayName = stringResource(R.string.tiles_icon_routine_auto),
        ),
        horizontalPadding = HpSpace.PAGE_PADDING,
        modifier = Modifier.bleed(HpSpace.PAGE_PADDING),
    )
    HpFormSection(title = stringResource(R.string.tiles_colour), trailing = paletteName(draft.color.palette)) {
        HpColorSwatches(
            selected = draft.color.palette,
            onSelect = { palette -> onEdit { copy(color = ColorKey.fromWire(palette.wire)) } },
        )
    }
}

@Composable
private fun RoutineOverlays(state: RoutineEditorState, onEvent: (RoutineEditorEvent) -> Unit) {
    val close = { onEvent(RoutineEditorEvent.CloseOverlay) }
    when (state.overlay) {
        RoutineOverlay.NONE -> Unit

        RoutineOverlay.DISCARD -> HpDiscardCard(
            body = stringResource(R.string.tiles_discard_routine),
            onKeepEditing = close,
            onDiscard = { onEvent(RoutineEditorEvent.Discard) },
        )

        RoutineOverlay.DELETE -> HpConfirmCard(
            title = stringResource(R.string.tiles_delete_title, state.routineName),
            body = stringResource(R.string.tiles_delete_routine_body),
            confirmLabel = stringResource(R.string.tiles_delete_routine),
            cancelLabel = stringResource(R.string.tiles_keep_it),
            onConfirm = { onEvent(RoutineEditorEvent.Delete) },
            onCancel = close,
        )
    }
}
