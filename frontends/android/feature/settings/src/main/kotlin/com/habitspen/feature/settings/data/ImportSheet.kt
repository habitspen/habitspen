package com.habitspen.feature.settings.data

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.ImportMode
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.controls.HpSegmented
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.groupDigits
import com.habitspen.feature.settings.R

/** The sheet over the Data page while a picked file waits to be taken in. It can't be closed while it is. */
@Composable
internal fun ImportSheet(preview: ImportPreview?, onEvent: (DataEvent) -> Unit) {
    // What the sheet showed stays on it while it slides away.
    var last by remember { mutableStateOf(preview) }
    if (preview != null) last = preview
    val shown = last ?: return
    HpSheet(
        visible = preview != null,
        onDismiss = { onEvent(DataEvent.CancelImport) },
        canClose = preview?.isImporting != true,
        onClosed = { last = null },
    ) {
        ImportForm(preview = shown, onEvent = onEvent)
    }
}

/** What the file holds, how it is taken in, and the two ways out. */
@Composable
internal fun ImportForm(preview: ImportPreview, onEvent: (DataEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 24.dp),
    ) {
        BasicText(
            text = stringResource(R.string.settings_import_title, preview.label),
            style = HpType.display(sizeSp = 24f, color = colors.ink, letterSpacingSp = -0.5f),
        )
        BasicText(
            text = countsLine(preview),
            style = HpType.body(sizeSp = 14f, color = colors.muted),
            modifier = Modifier.padding(top = 8.dp),
        )
        if (preview.skippedRows > 0) {
            BasicText(
                text = stringResource(R.string.settings_skipped_rows, groupDigits(preview.skippedRows)),
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        ModeChoice(preview = preview, onEvent = onEvent)
        Ways(preview = preview, onEvent = onEvent)
    }
}

@Composable
private fun countsLine(preview: ImportPreview): String = stringResource(
    R.string.settings_import_counts,
    pluralStringResource(
        id = R.plurals.settings_count_routines,
        count = preview.routines,
        groupDigits(preview.routines),
    ),
    pluralStringResource(id = R.plurals.settings_count_habits, count = preview.habits, groupDigits(preview.habits)),
    pluralStringResource(
        id = R.plurals.settings_count_check_ins,
        count = preview.checkIns,
        groupDigits(preview.checkIns),
    ),
    pluralStringResource(
        id = R.plurals.settings_count_journals,
        count = preview.journals,
        groupDigits(preview.journals),
    ),
    pluralStringResource(
        id = R.plurals.settings_count_entries,
        count = preview.journalEntries,
        groupDigits(preview.journalEntries),
    ),
)

@Composable
private fun ModeChoice(preview: ImportPreview, onEvent: (DataEvent) -> Unit) {
    val colors = HpTheme.colors
    val isReplace = preview.mode == ImportMode.REPLACE_ALL
    HpSegmented(
        options = listOf(
            stringResource(R.string.settings_import_merge),
            stringResource(R.string.settings_import_replace),
        ),
        selectedIndex = if (isReplace) 1 else 0,
        onSelect = { onEvent(DataEvent.ChooseMode(if (it == 1) ImportMode.REPLACE_ALL else ImportMode.MERGE)) },
        enabled = !preview.isImporting,
        descriptions = listOf(
            stringResource(R.string.settings_import_merge_spoken),
            stringResource(R.string.settings_import_replace_spoken),
        ),
        modifier = Modifier.padding(top = 16.dp),
    )
    BasicText(
        text = stringResource(
            if (isReplace) R.string.settings_import_replace_line else R.string.settings_import_merge_line,
        ),
        style = HpType.body(sizeSp = 14f, color = colors.muted),
        modifier = Modifier.padding(top = 10.dp),
    )
    if (preview.isConfirming) Warning(stringResource(R.string.settings_import_confirm_line))
    preview.error?.let { Warning(importErrorText(it)) }
}

@Composable
private fun Warning(text: String) {
    BasicText(
        text = text,
        style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.destructive),
        modifier = Modifier.padding(top = 12.dp),
    )
}

@Composable
private fun Ways(preview: ImportPreview, onEvent: (DataEvent) -> Unit) {
    val go = when {
        preview.isImporting -> R.string.settings_import_busy
        preview.isConfirming -> R.string.settings_import_confirm
        else -> R.string.settings_import_go
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HpPillButton(
            minHeight = 40.dp,
            label = stringResource(R.string.settings_import_cancel),
            onClick = { onEvent(DataEvent.CancelImport) },
            primary = false,
            enabled = !preview.isImporting,
            modifier = Modifier.weight(1f),
        )
        HpPillButton(
            minHeight = 40.dp,
            label = stringResource(go),
            onClick = { onEvent(DataEvent.ConfirmImport) },
            enabled = !preview.isImporting,
            modifier = Modifier.weight(1f),
        )
    }
}
