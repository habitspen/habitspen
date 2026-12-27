package com.habitspen.feature.journal.sheets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.model.JournalLink
import com.habitspen.feature.journal.tab.EntryView
import com.habitspen.feature.journal.tab.JournalEvent
import com.habitspen.feature.journal.tab.JournalSheet
import com.habitspen.feature.journal.tab.JournalUiState

/** The Journals sheet, the filter sheet, the journal editor and an entry's sheet. */
@Composable
internal fun JournalSheets(state: JournalUiState, onEvent: (JournalEvent) -> Unit, links: SheetLinks) {
    // What the sheet showed stays on it while it slides away.
    var last by remember { mutableStateOf(state.sheet) }
    val asked = state.sheet
    if (asked != null) last = asked
    val shown = last ?: return
    var picksDay by rememberSaveable { mutableStateOf(false) }
    val editor = (asked as? JournalSheet.Editor)?.editor
    val close = {
        onEvent(if (shown is JournalSheet.Editor) JournalEvent.EditorClose else JournalEvent.CloseSheet)
    }
    HpSheet(
        visible = asked != null,
        onDismiss = close,
        // A changed editor asks before it goes.
        canClose = editor == null || !editor.dirty,
        onCloseBlocked = close,
        onClosed = { last = null },
        // An entry has its own header at the very top.
        showHandle = shown !is JournalSheet.Entry,
        isEditor = shown is JournalSheet.Editor,
    ) {
        when (shown) {
            is JournalSheet.Journals -> JournalsSheetContent(
                choices = shown.choices,
                onPick = { onEvent(JournalEvent.PickJournal(it)) },
                onEdit = { onEvent(JournalEvent.OpenEditor(it)) },
                onNew = { onEvent(JournalEvent.OpenEditor(null)) },
            )

            is JournalSheet.Filter -> FilterSheetContent(options = shown.options, onEvent = onEvent)

            is JournalSheet.Editor -> JournalEditorContent(editor = shown.editor, onEvent = onEvent)

            is JournalSheet.Entry -> EntryContent(
                entry = shown.entry,
                actions = entryActions(shown.entry, onEvent, links) { picksDay = true },
            )
        }
    }
    val entry = (asked as? JournalSheet.Entry)?.entry
    // A closed entry takes its day picker with it, so the next one doesn't open with it.
    val isEntryOpen = entry != null
    LaunchedEffect(isEntryOpen) { if (!isEntryOpen) picksDay = false }
    if (entry != null) {
        HpSheet(visible = picksDay, onDismiss = { picksDay = false }) {
            DayPickerContent(
                selected = entry.day,
                today = entry.today,
                onPick = { day ->
                    picksDay = false
                    if (day != entry.day) onEvent(JournalEvent.MoveEntry(entry.id, day))
                },
            )
        }
    }
}

private fun entryActions(
    entry: EntryView,
    onEvent: (JournalEvent) -> Unit,
    links: SheetLinks,
    onPickDay: () -> Unit,
): EntryActions = EntryActions(
    onClose = { onEvent(JournalEvent.CloseSheet) },
    onEdit = { links.onEdit(entry.id) },
    onDelete = { onEvent(JournalEvent.DeleteEntry(entry.id)) },
    onPickDay = onPickDay,
    onTag = { onEvent(JournalEvent.FilterByTag(it)) },
    onLink = { link ->
        when (link) {
            is JournalLink.ToHabit -> {
                onEvent(JournalEvent.CloseSheet)
                links.onOpenHabit(link.habitId)
            }

            is JournalLink.ToRoutine -> onEvent(JournalEvent.FilterByLink(link))
        }
    },
)
