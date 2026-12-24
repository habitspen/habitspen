package com.habitspen.feature.journal.tab

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.refusalText
import com.habitspen.feature.journal.R
import com.habitspen.core.ui.R as UiR

/** The toast a [notice] is shown as; [undo] brings a deleted entry back. */
@Composable
internal fun noticeWords(notice: JournalNotice, undo: (JournalEntry) -> Unit): ToastWords = when (notice) {
    is JournalNotice.Added -> ToastWords(stringResource(R.string.journal_added, notice.name))

    JournalNotice.Saved -> ToastWords(stringResource(R.string.journal_saved))

    JournalNotice.DateUpdated -> ToastWords(stringResource(R.string.journal_date_updated))

    is JournalNotice.Deleted -> ToastWords(stringResource(R.string.journal_deleted, notice.name))

    is JournalNotice.EntryDeleted -> ToastWords(
        text = stringResource(R.string.journal_entry_deleted),
        undo = { undo(notice.entry) },
    )

    is JournalNotice.Refused -> ToastWords(refusalText(notice.problem), isLong = true)

    is JournalNotice.Failed -> ToastWords(
        text = stringResource(if (notice.storageFull) UiR.string.ui_save_failed_full else UiR.string.ui_save_failed),
        isLong = true,
    )
}
