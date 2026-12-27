package com.habitspen.feature.tiles.habit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpColorSwatches
import com.habitspen.core.designsystem.controls.HpConfirmCard
import com.habitspen.core.designsystem.controls.HpDaysPicker
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.controls.HpFormSection
import com.habitspen.core.designsystem.controls.HpIconPicker
import com.habitspen.core.designsystem.controls.HpNameInput
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.paletteName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.domain.limits.SOFT_MAX_HABIT_NAME
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.codePointLength
import com.habitspen.core.ui.GuardSheet
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.logHint
import com.habitspen.core.ui.logLabel
import com.habitspen.feature.tiles.R
import com.habitspen.feature.tiles.editor.AskPermission
import com.habitspen.feature.tiles.editor.DeleteButton
import com.habitspen.feature.tiles.editor.EditorDivider
import com.habitspen.feature.tiles.editor.EditorError
import com.habitspen.feature.tiles.editor.EditorSheet
import com.habitspen.feature.tiles.editor.GroupNamePanel
import com.habitspen.feature.tiles.editor.WideButton
import com.habitspen.feature.tiles.editor.WideButtonLook
import com.habitspen.feature.tiles.editor.bleed
import com.habitspen.feature.tiles.editor.saveProblemText
import com.habitspen.feature.tiles.navigation.EditorOutcome

@Composable
internal fun HabitEditorScreen(
    viewModel: HabitEditorViewModel,
    onDone: (EditorOutcome) -> Unit,
    onHistory: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val outcome = state.outcome
    if (outcome != null) {
        LaunchedEffect(outcome) {
            onDone(outcome)
            viewModel.onEvent(HabitEditorEvent.OutcomeHandled)
        }
    }
    AskPermission(
        step = state.permission,
        onShown = { viewModel.onEvent(HabitEditorEvent.PermissionShown) },
        onAnswered = { viewModel.onEvent(HabitEditorEvent.PermissionAnswered(it)) },
    )
    HabitEditorContent(state = state, onEvent = viewModel::onEvent, onHistory = onHistory, modifier = modifier)
}

/** The habit editor (E-01 to E-09, stage-b-screens.md §5). */
@Composable
internal fun HabitEditorContent(
    state: HabitEditorState,
    onEvent: (HabitEditorEvent) -> Unit,
    onHistory: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    GuardSheet(
        canClose = !state.dirty && state.overlay == HabitOverlay.NONE,
        onCloseBlocked = { onEvent(HabitEditorEvent.Close) },
    )
    EditorSheet(
        title = stringResource(if (state.isNew) R.string.tiles_habit_new_title else R.string.tiles_habit_edit_title),
        saveLabel = stringResource(if (state.isNew) R.string.tiles_add else R.string.tiles_save),
        canSave = state.canSave,
        onSave = { onEvent(HabitEditorEvent.Save) },
        onCancel = { onEvent(HabitEditorEvent.Close) },
        modifier = modifier,
        overlay = { HabitOverlays(state = state, onEvent = onEvent) },
    ) {
        if (state.ready) {
            HabitForm(state = state, onEvent = onEvent)
            if (!state.isNew) HabitEndActions(state = state, onEvent = onEvent, onHistory = onHistory)
        }
    }
}

@Composable
private fun HabitForm(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit) {
    val draft = state.draft
    val edit = { change: HabitDraft.() -> HabitDraft -> onEvent(HabitEditorEvent.Edit(change)) }
    val icon = resolveHabitIcon(icon = IconKey(draft.icon), kind = draft.kind, color = draft.color)
    val color = HabitColors.forPalette(draft.color.palette, HpTheme.colors.isDark).color

    HabitPreview(draft = draft, icon = icon)
    state.problem?.let { EditorError(text = saveProblemText(it)) }
    HpFormSection(
        title = stringResource(R.string.tiles_name),
        trailing = stringResource(R.string.tiles_count, draft.name.codePointLength(), SOFT_MAX_HABIT_NAME),
        trailingMuted = true,
    ) {
        HpNameInput(
            value = draft.name,
            onValueChange = { edit { copy(name = it) } },
            softMax = SOFT_MAX_HABIT_NAME,
            hardMax = MAX_HABIT_NAME,
            placeholder = stringResource(R.string.tiles_habit_name_placeholder),
            large = true,
        )
    }
    HpFormSection(
        title = stringResource(R.string.tiles_type),
        hint = if (state.isNew) logHint(draft.kind) else stringResource(R.string.tiles_type_locked),
    ) {
        HpSegmented(
            options = HabitKind.entries.map { logLabel(it) },
            selectedIndex = draft.kind.ordinal,
            onSelect = { index -> edit { copy(kind = HabitKind.entries[index]) } },
            enabled = state.isNew,
        )
    }
    HpIconPicker(
        selected = IconKey(icon.wire),
        onSelect = { key -> edit { copy(icon = key.wire) } },
        title = stringResource(R.string.tiles_icon),
        selectedColor = color,
        horizontalPadding = HpSpace.PAGE_PADDING,
        modifier = Modifier.bleed(HpSpace.PAGE_PADDING),
    )
    HpFormSection(title = stringResource(R.string.tiles_colour), trailing = paletteName(draft.color.palette)) {
        HpColorSwatches(
            selected = draft.color.palette,
            onSelect = { palette -> edit { copy(color = ColorKey.fromWire(palette.wire)) } },
        )
    }
    HpFormSection(
        title = stringResource(R.string.tiles_days),
        trailing = daysText(draft.days),
        hint = if (draft.days == WeekdayMask.NONE) stringResource(R.string.tiles_pick_a_day) else null,
        hintIsError = true,
    ) {
        HpDaysPicker(mask = draft.days, onChange = { edit { copy(weekdays = it.bits) } }, selectedColor = color)
    }
    HabitMoreOptions(state = state, onEvent = onEvent)
}

@Composable
private fun HabitEndActions(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit, onHistory: (() -> Unit)?) {
    val colors = HpTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        // 16 below the line, as in today's app, where the buttons are 12 apart.
        EditorDivider(modifier = Modifier.padding(bottom = HpSpace.XS))
        if (onHistory != null) {
            WideButton(
                label = stringResource(R.string.tiles_history),
                icon = HpUiIcons.STATS,
                look = WideButtonLook(
                    fill = colors.surface,
                    ink = colors.onSurfaceStrong,
                    border = colors.hairBorder,
                    borderWidth = 1.dp,
                ),
                onClick = onHistory,
            )
        }
        if (!state.archived) {
            Column(verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
                WideButton(
                    label = stringResource(R.string.tiles_archive_habit),
                    icon = HpUiIcons.ARCHIVE,
                    look = WideButtonLook(
                        fill = colors.card,
                        ink = colors.ink,
                        border = colors.line,
                        borderWidth = 1.5.dp,
                    ),
                    onClick = { onEvent(HabitEditorEvent.Archive) },
                )
                BasicText(
                    text = stringResource(R.string.tiles_archive_hint),
                    modifier = Modifier.fillMaxWidth(),
                    style = HpType.body(
                        sizeSp = 14f,
                        weight = FontWeight.Medium,
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
        DeleteButton(
            label = stringResource(R.string.tiles_delete_habit),
            onClick = { onEvent(HabitEditorEvent.AskDelete) },
        )
    }
}

@Composable
private fun HabitOverlays(state: HabitEditorState, onEvent: (HabitEditorEvent) -> Unit) {
    val close = { onEvent(HabitEditorEvent.CloseOverlay) }
    when (state.overlay) {
        HabitOverlay.NONE -> Unit

        HabitOverlay.DISCARD -> HpDiscardCard(
            body = stringResource(R.string.tiles_discard_habit),
            onKeepEditing = close,
            onDiscard = { onEvent(HabitEditorEvent.Discard) },
        )

        HabitOverlay.DELETE -> HpConfirmCard(
            title = stringResource(R.string.tiles_delete_title, state.habitName),
            body = stringResource(R.string.tiles_delete_habit_body),
            confirmLabel = stringResource(R.string.tiles_delete_habit),
            cancelLabel = stringResource(R.string.tiles_keep_it),
            onConfirm = { onEvent(HabitEditorEvent.Delete) },
            onCancel = close,
        )

        HabitOverlay.NEW_GROUP -> GroupNamePanel(
            groups = state.groups,
            onCreate = { name ->
                onEvent(HabitEditorEvent.Edit { copy(newGroup = name, groupId = null) })
                close()
            },
            onCancel = close,
        )
    }
}
