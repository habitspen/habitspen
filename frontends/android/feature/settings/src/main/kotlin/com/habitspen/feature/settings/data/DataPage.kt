package com.habitspen.feature.settings.data

import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.GuestButtons
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsPageFrame
import com.habitspen.feature.settings.page.SettingsSection

private val SECTION_GAP = 26.dp

/** What a picked file may be: the same list for a restore and an import (04b §2). */
private val OPENABLE = arrayOf(
    "application/json",
    "text/csv",
    "text/comma-separated-values",
    "application/zip",
    "text/*",
    "application/octet-stream",
)

@Composable
internal fun DataScreen(
    viewModel: DataViewModel,
    onBack: () -> Unit,
    onNotYet: () -> Unit,
    onToast: (ToastWords) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    FilePickers(request = state.pick, onEvent = viewModel::onEvent)
    val notice = state.notice
    // Under the delete card a toast would be hidden: the card says it itself.
    if (notice != null && state.question != DataQuestion.DeleteAll) {
        val words = noticeWords(notice)
        val say by rememberUpdatedState(onToast)
        LaunchedEffect(notice) {
            say(words)
            viewModel.onEvent(DataEvent.NoticeShown)
        }
    }
    DataContent(
        state = state,
        onEvent = viewModel::onEvent,
        onBack = onBack,
        onNotYet = onNotYet,
        modifier = modifier,
    )
}

/** Opens Android's window for a file when the state asks for one, and hands the answer back. */
@Composable
private fun FilePickers(request: PickRequest?, onEvent: (DataEvent) -> Unit) {
    val answer by rememberUpdatedState(onEvent)
    val newJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        answer(DataEvent.Picked(it?.toString()))
    }
    val newCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {
        answer(DataEvent.Picked(it?.toString()))
    }
    val existing = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
        answer(DataEvent.Picked(it?.toString()))
    }
    LaunchedEffect(request) {
        if (request == null) return@LaunchedEffect
        try {
            when (request.pick) {
                Pick.SAVE_BACKUP -> newJson.launch(request.suggestedName)
                Pick.SAVE_HABITS, Pick.SAVE_JOURNAL -> newCsv.launch(request.suggestedName)
                Pick.OPEN_BACKUP, Pick.OPEN_IMPORT -> existing.launch(OPENABLE)
            }
            answer(DataEvent.PickerShown)
        } catch (_: ActivityNotFoundException) {
            answer(DataEvent.NoPicker)
        }
    }
}

/** A guest's **Data & sync**: the backup file, the two CSV files, import, and deleting it all. */
@Composable
internal fun DataContent(
    state: DataUiState,
    onEvent: (DataEvent) -> Unit,
    onBack: () -> Unit,
    onNotYet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        SettingsPageFrame(title = stringResource(R.string.settings_data), onBack = onBack) {
            BackupSection(state = state, onEvent = onEvent)
            Spacer(Modifier.height(SECTION_GAP))
            SettingsSection(
                title = stringResource(R.string.settings_sync_heading),
                description = stringResource(R.string.settings_sync_line),
            ) {
                GuestButtons(onLogIn = onNotYet, onCreateAccount = onNotYet)
            }
            Spacer(Modifier.height(SECTION_GAP))
            SettingsSection(
                title = stringResource(R.string.settings_delete_heading),
                description = stringResource(R.string.settings_delete_line),
            ) {
                OutlinePill(
                    label = stringResource(R.string.settings_delete_button),
                    icon = null,
                    destructive = true,
                    enabled = state.busy == null,
                    onClick = { onEvent(DataEvent.AskDelete) },
                )
            }
        }
        ImportSheet(preview = state.import, onEvent = onEvent)
    }
    Question(state = state, onEvent = onEvent)
}

@Composable
private fun BackupSection(state: DataUiState, onEvent: (DataEvent) -> Unit) {
    val isIdle = state.busy == null
    SettingsSection(
        title = stringResource(R.string.settings_backup_heading),
        description = stringResource(R.string.settings_backup_line),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            BackupButton(R.string.settings_save_backup, DataAction.SAVE_BACKUP, isIdle, onEvent)
            BackupButton(R.string.settings_restore_backup, DataAction.RESTORE, isIdle, onEvent)
            BackupButton(R.string.settings_export_habits, DataAction.EXPORT_HABITS, isIdle, onEvent)
            BackupButton(R.string.settings_export_journal, DataAction.EXPORT_JOURNAL, isIdle, onEvent)
            BackupButton(R.string.settings_import, DataAction.IMPORT, isIdle, onEvent)
        }
        val problem = state.problem
        if (problem != null) {
            BasicText(
                text = restoreProblemText(problem),
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = HpTheme.colors.destructive,
                    lineHeightMultiple = 1.4f,
                ),
                modifier = Modifier.padding(top = HpSpace.M).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Row(modifier = Modifier.padding(top = HpSpace.M), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HpIcon(
                icon = HpUiIcons.SHIELD_ALERT,
                size = 16.dp,
                tint = HpTheme.colors.accent,
                modifier = Modifier.padding(top = 2.dp),
            )
            BasicText(
                text = stringResource(R.string.settings_backup_warning),
                style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted, lineHeightMultiple = 1.4f),
            )
        }
    }
}

@Composable
private fun BackupButton(label: Int, action: DataAction, isIdle: Boolean, onEvent: (DataEvent) -> Unit) {
    val isFromFile = action == DataAction.RESTORE || action == DataAction.IMPORT
    val icon = if (isFromFile) HpUiIcons.HISTORY else HpUiIcons.DOWNLOAD
    OutlinePill(
        label = stringResource(label),
        icon = icon,
        enabled = isIdle,
        onClick = { onEvent(DataEvent.Start(action)) },
    )
}

@Composable
private fun Question(state: DataUiState, onEvent: (DataEvent) -> Unit) {
    when (val question = state.question) {
        is DataQuestion.Restore -> RestoreCard(question = question, onEvent = onEvent)
        DataQuestion.DeleteAll -> DeleteCard(state = state, onEvent = onEvent)
        null -> Unit
    }
}

@Composable
private fun RestoreCard(question: DataQuestion.Restore, onEvent: (DataEvent) -> Unit) {
    val summary = stringResource(
        R.string.settings_restore_body,
        pluralStringResource(
            id = R.plurals.settings_count_habits,
            count = question.habits,
            groupDigits(question.habits),
        ),
        pluralStringResource(
            id = R.plurals.settings_count_routines,
            count = question.routines,
            groupDigits(question.routines),
        ),
        pluralStringResource(
            id = R.plurals.settings_count_entries,
            count = question.journalEntries,
            groupDigits(question.journalEntries),
        ),
    )
    val overLimits = stringResource(R.string.settings_restore_over_limits)
    GuestConfirmCard(
        title = stringResource(R.string.settings_restore_title),
        body = if (question.overLimits) "$summary\n\n$overLimits" else summary,
        answer = ConfirmAnswer(label = stringResource(R.string.settings_restore_confirm)),
        cancel = stringResource(R.string.settings_restore_keep),
        onConfirm = { onEvent(DataEvent.Restore(replace = true)) },
        onCancel = { onEvent(DataEvent.Restore(replace = false)) },
    )
}

@Composable
private fun DeleteCard(state: DataUiState, onEvent: (DataEvent) -> Unit) {
    val saved = state.notice?.let { noticeWords(it).text }
    GuestConfirmCard(
        title = stringResource(R.string.settings_delete_title),
        body = stringResource(R.string.settings_delete_body),
        answer = ConfirmAnswer(
            label = stringResource(R.string.settings_delete_confirm),
            isDestructive = true,
            isEnabled = state.busy == null,
        ),
        cancel = stringResource(R.string.settings_delete_keep),
        onConfirm = { onEvent(DataEvent.Delete(confirmed = true)) },
        onCancel = { onEvent(DataEvent.Delete(confirmed = false)) },
    ) {
        OutlinePill(
            label = stringResource(R.string.settings_save_backup),
            icon = HpUiIcons.DOWNLOAD,
            enabled = state.busy == null,
            onClick = { onEvent(DataEvent.Start(DataAction.SAVE_BACKUP)) },
            modifier = Modifier.padding(top = 14.dp),
        )
        if (saved != null) {
            BasicText(
                text = saved,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.ink),
                modifier = Modifier.padding(top = HpSpace.S).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}
