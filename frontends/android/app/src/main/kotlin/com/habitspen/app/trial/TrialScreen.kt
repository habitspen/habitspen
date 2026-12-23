package com.habitspen.app.trial

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.app.R
import com.habitspen.core.model.HabitKind

private const val BORDER_GRAY_ARGB = 0xFFD4D4D8
private const val MUTED_TEXT_ARGB = 0xFF52525B
private const val DISABLED_TEXT_ARGB = 0xFFA1A1AA
private const val ERROR_TEXT_ARGB = 0xFFB91C1C
private const val BUTTON_BG_ARGB = 0xFFF4F4F5

private const val SCREEN_PAD_DP = 16
private const val SECTION_GAP_DP = 12
private const val ROW_GAP_DP = 8
private const val BOX_PAD_DP = 10
private const val BUTTON_PAD_H_DP = 12
private const val BUTTON_PAD_V_DP = 8
private const val CORNER_DP = 6
private const val BORDER_DP = 1
private const val DATE_SP = 18
private const val SCORE_SP = 20
private const val BODY_SP = 15
private const val SMALL_SP = 14

/**
 * Stateful Stage A trial screen connecting [TrialViewModel] to [TrialContent] (deleted in Stage B).
 */
@Composable
internal fun TrialScreen(viewModel: TrialViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    TrialContent(
        state = state,
        onEvent = viewModel::onEvent,
        modifier = modifier,
    )
}

/**
 * Plain scrolling column for verifying Stage A scoring, streaks, and persistence on real phones
 * (stage-a.md §3 A7; deleted in Stage B).
 */
@Composable
internal fun TrialContent(state: TrialUiState, onEvent: (TrialEvent) -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color.White)
            .safeDrawingPadding()
            .padding(SCREEN_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(SECTION_GAP_DP.dp),
    ) {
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlainButton(label = stringResource(R.string.app_trial_prev_day), enabled = true, onClick = onPrev)
        BasicText(
            text = dateLabel,
            style = TextStyle(color = Color.Black, fontSize = DATE_SP.sp, fontWeight = FontWeight.SemiBold),
        )
        PlainButton(label = stringResource(R.string.app_trial_next_day), enabled = canGoNext, onClick = onNext)
    }
}

@Composable
private fun SummaryBox(state: TrialUiState) {
    val scoreText = state.score?.let { stringResource(R.string.app_trial_score_format, it.toString()) }
        ?: stringResource(R.string.app_trial_nothing_due)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(BORDER_DP.dp, Color(BORDER_GRAY_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .padding(BOX_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp),
    ) {
        BasicText(
            text = scoreText,
            style = TextStyle(color = Color.Black, fontSize = SCORE_SP.sp, fontWeight = FontWeight.Bold),
        )
        BasicText(
            text = pluralStringResource(
                id = R.plurals.app_trial_done_format,
                count = state.due,
                state.complete,
                state.due,
            ),
            style = TextStyle(color = Color.Black, fontSize = BODY_SP.sp),
        )
        BasicText(
            text = stringResource(R.string.app_trial_perfect_streak_format, state.perfectStreak),
            style = TextStyle(color = Color(MUTED_TEXT_ARGB), fontSize = SMALL_SP.sp),
        )
    }
}

@Composable
private fun HabitRowBox(row: TrialHabitRow, onTick: () -> Unit, onClear: () -> Unit) {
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
            .border(BORDER_DP.dp, Color(BORDER_GRAY_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .padding(BOX_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp),
    ) {
        BasicText(
            text = row.name,
            style = TextStyle(color = Color.Black, fontSize = BODY_SP.sp, fontWeight = FontWeight.SemiBold),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val details = "${kindLabel(row.kind)} · $valueText · " +
                stringResource(R.string.app_trial_habit_streak_format, row.streak)
            BasicText(
                text = details,
                style = TextStyle(color = Color(MUTED_TEXT_ARGB), fontSize = SMALL_SP.sp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp)) {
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(BORDER_DP.dp, Color(BORDER_GRAY_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .padding(BOX_PAD_DP.dp),
        verticalArrangement = Arrangement.spacedBy(ROW_GAP_DP.dp),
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
                style = TextStyle(color = Color(ERROR_TEXT_ARGB), fontSize = SMALL_SP.sp),
            )
        }
    }
}

@Composable
private fun DraftNameInput(draftName: String, onNameChanged: (String) -> Unit) {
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
            .border(BORDER_DP.dp, Color(BORDER_GRAY_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .padding(BOX_PAD_DP.dp),
    ) {
        if (textState.text.isEmpty()) {
            BasicText(
                text = stringResource(R.string.app_trial_name_placeholder),
                style = TextStyle(color = Color(DISABLED_TEXT_ARGB), fontSize = BODY_SP.sp),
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
            textStyle = TextStyle(color = Color.Black, fontSize = BODY_SP.sp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PlainButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val textColor = if (enabled) Color.Black else Color(DISABLED_TEXT_ARGB)
    Box(
        modifier = Modifier
            .background(Color(BUTTON_BG_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .border(BORDER_DP.dp, Color(BORDER_GRAY_ARGB), RoundedCornerShape(CORNER_DP.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = BUTTON_PAD_H_DP.dp, vertical = BUTTON_PAD_V_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = TextStyle(color = textColor, fontSize = SMALL_SP.sp, fontWeight = FontWeight.Medium),
        )
    }
}

@Composable
private fun kindLabel(kind: HabitKind): String = when (kind) {
    HabitKind.CHECK -> stringResource(R.string.app_trial_kind_check)
    HabitKind.PERCENT -> stringResource(R.string.app_trial_kind_percent)
    HabitKind.AVOID -> stringResource(R.string.app_trial_kind_avoid)
}
