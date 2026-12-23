package com.habitspen.app.trial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.app.R
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.HabitKind

private const val BORDER_DP = 1
private const val DATE_SP = 18f
private const val SCORE_SP = 22f
private const val BODY_SP = 15f
private const val SMALL_SP = 14f

/**
 * Stateful Stage A trial screen connecting [TrialViewModel] to [TrialContent] (deleted in B6).
 */
@Composable
internal fun TrialScreen(
    viewModel: TrialViewModel,
    modifier: Modifier = Modifier,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TrialContent(
        state = state,
        onEvent = viewModel::onEvent,
        bottomInset = bottomInset,
        modifier = modifier,
    )
}

/**
 * Stage A trial screen styled with Habits Pen colours and typography until Today arrives in B6.
 */
@Composable
internal fun TrialContent(
    state: TrialUiState,
    onEvent: (TrialEvent) -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = HpSpace.TAB_PADDING,
            end = HpSpace.TAB_PADDING,
            top = HpSpace.TAB_TOP_PADDING,
            bottom = bottomInset + HpSpace.XL,
        ),
        verticalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        item {
            HpTabHeader(
                title = { HpPageTitle(title = stringResource(R.string.app_trial_heading)) },
            )
        }
        item {
            DateBar(
                dateLabel = state.dateLabel,
                canGoNext = state.canGoNext,
                onPrev = { onEvent(TrialEvent.PreviousDay) },
                onNext = { onEvent(TrialEvent.NextDay) },
            )
        }
        item { SummaryBox(state = state) }
        items(state.habits, key = { it.id.value }) { row ->
            HabitRowBox(
                row = row,
                onTick = { onEvent(TrialEvent.TickHabit(row.id)) },
                onClear = { onEvent(TrialEvent.ClearHabit(row.id)) },
            )
        }
        item {
            AddHabitBox(
                draftName = state.draftName,
                draftKind = state.draftKind,
                refusalText = state.refusalText,
                onNameChanged = { onEvent(TrialEvent.DraftNameChanged(it)) },
                onCycleKind = { onEvent(TrialEvent.CycleKind) },
                onAdd = { onEvent(TrialEvent.AddHabit) },
            )
        }
    }
}

@Composable
private fun DateBar(dateLabel: String, canGoNext: Boolean, onPrev: () -> Unit, onNext: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlainButton(label = stringResource(R.string.app_trial_prev_day), enabled = true, onClick = onPrev)
        BasicText(
            text = dateLabel,
            style = HpType.display(sizeSp = DATE_SP, weight = FontWeight.SemiBold, color = colors.ink)
                .copy(textAlign = TextAlign.Center),
            modifier = Modifier.weight(1f),
        )
        PlainButton(label = stringResource(R.string.app_trial_next_day), enabled = canGoNext, onClick = onNext)
    }
}

@Composable
private fun SummaryBox(state: TrialUiState) {
    val colors = HpTheme.colors
    val scoreText = state.score?.let { stringResource(R.string.app_trial_score_format, it.toString()) }
        ?: stringResource(R.string.app_trial_nothing_due)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card, HpRadii.shape(HpRadii.R22))
            .border(BORDER_DP.dp, colors.line, HpRadii.shape(HpRadii.R22))
            .padding(HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = scoreText,
            style = HpType.display(sizeSp = SCORE_SP, weight = FontWeight.SemiBold, color = colors.ink),
        )
        BasicText(
            text = pluralStringResource(
                id = R.plurals.app_trial_done_format,
                count = state.due,
                state.complete,
                state.due,
            ),
            style = HpType.body(sizeSp = BODY_SP, weight = FontWeight.Medium, color = colors.ink),
        )
        BasicText(
            text = stringResource(R.string.app_trial_perfect_streak_format, state.perfectStreak),
            style = HpType.body(sizeSp = SMALL_SP, weight = FontWeight.Medium, color = colors.muted),
        )
    }
}

@Composable
private fun HabitRowBox(row: TrialHabitRow, onTick: () -> Unit, onClear: () -> Unit) {
    val colors = HpTheme.colors
    val valueText = row.value?.let { stringResource(R.string.app_trial_value_percent_format, it) }
        ?: stringResource(R.string.app_trial_value_none)
    val actionLabel = if (row.kind == HabitKind.PERCENT) {
        stringResource(R.string.app_trial_button_plus_ten)
    } else {
        stringResource(R.string.app_trial_button_tick)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card, HpRadii.shape(HpRadii.R20))
            .border(BORDER_DP.dp, colors.line, HpRadii.shape(HpRadii.R20))
            .padding(HpSpace.M),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = row.name,
            style = HpType.body(sizeSp = BODY_SP, weight = FontWeight.SemiBold, color = colors.ink),
        )
        // Reason: FlowRow wraps temporary trial action buttons cleanly at 2x system text scale.
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(HpSpace.S),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            val details = stringResource(
                R.string.app_trial_row_details_format,
                kindLabel(row.kind),
                valueText,
                row.streak,
            )
            BasicText(
                text = details,
                style = HpType.body(sizeSp = SMALL_SP, weight = FontWeight.Medium, color = colors.muted),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
                PlainButton(label = actionLabel, enabled = true, onClick = onTick)
                PlainButton(label = stringResource(R.string.app_trial_button_clear), enabled = true, onClick = onClear)
            }
        }
    }
}

@Composable
private fun AddHabitBox(
    draftName: String,
    draftKind: HabitKind,
    refusalText: String?,
    onNameChanged: (String) -> Unit,
    onCycleKind: () -> Unit,
    onAdd: () -> Unit,
) {
    val colors = HpTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card, HpRadii.shape(HpRadii.R20))
            .border(BORDER_DP.dp, colors.line, HpRadii.shape(HpRadii.R20))
            .padding(HpSpace.M),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        DraftNameInput(draftName = draftName, onNameChanged = onNameChanged)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlainButton(label = kindLabel(draftKind), enabled = true, onClick = onCycleKind)
            PlainButton(label = stringResource(R.string.app_trial_button_add), enabled = true, onClick = onAdd)
        }
        if (refusalText != null) {
            BasicText(
                text = refusalText,
                style = HpType.body(sizeSp = SMALL_SP, weight = FontWeight.Medium, color = colors.destructive),
            )
        }
    }
}

@Composable
private fun DraftNameInput(draftName: String, onNameChanged: (String) -> Unit) {
    val colors = HpTheme.colors
    val textState = rememberTextFieldState(initialText = draftName)
    val latestDraftName by rememberUpdatedState(draftName)
    val latestOnNameChanged by rememberUpdatedState(onNameChanged)
    LaunchedEffect(draftName) {
        if (textState.text.toString() != draftName) {
            textState.setTextAndPlaceCursorAtEnd(draftName)
        }
    }
    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() }.collect { current ->
            if (current != latestDraftName) {
                latestOnNameChanged(current)
            }
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.background, HpRadii.shape(HpRadii.R14))
            .border(BORDER_DP.dp, colors.line, HpRadii.shape(HpRadii.R14))
            .padding(HpSpace.M),
    ) {
        if (textState.text.isEmpty()) {
            BasicText(
                text = stringResource(R.string.app_trial_name_placeholder),
                style = HpType.body(sizeSp = BODY_SP, weight = FontWeight.Medium, color = colors.placeholder),
            )
        }
        BasicTextField(
            state = textState,
            inputTransformation = {
                val next = asCharSequence().toString()
                val allowed = clampTrialName(next = next, previous = originalText.toString())
                if (next != allowed) replace(start = 0, end = length, text = allowed)
            },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = HpType.body(sizeSp = BODY_SP, weight = FontWeight.Medium, color = colors.ink),
            cursorBrush = SolidColor(colors.accent),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PlainButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val textColor = if (enabled) colors.onSurfaceStrong else colors.placeholder
    Box(
        modifier = Modifier
            .background(colors.surface, HpRadii.shape(HpRadii.R14))
            .border(BORDER_DP.dp, colors.hairBorder, HpRadii.shape(HpRadii.R14))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = HpSpace.M, vertical = HpSpace.S),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(sizeSp = SMALL_SP, weight = FontWeight.SemiBold, color = textColor),
        )
    }
}

@Composable
private fun kindLabel(kind: HabitKind): String = when (kind) {
    HabitKind.CHECK -> stringResource(R.string.app_trial_kind_check)
    HabitKind.PERCENT -> stringResource(R.string.app_trial_kind_percent)
    HabitKind.AVOID -> stringResource(R.string.app_trial_kind_avoid)
}
