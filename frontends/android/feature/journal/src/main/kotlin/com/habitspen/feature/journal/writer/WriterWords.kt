package com.habitspen.feature.journal.writer

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.refusalText
import com.habitspen.feature.journal.R
import com.habitspen.core.ui.R as UiR

/** The toast a [notice] of the writer is shown as. */
@Composable
internal fun writerWords(notice: WriterNotice): ToastWords = when (notice) {
    WriterNotice.Saved -> ToastWords(stringResource(R.string.journal_entry_saved))

    WriterNotice.Updated -> ToastWords(stringResource(R.string.journal_entry_updated))

    WriterNotice.EmptyBody -> ToastWords(stringResource(R.string.journal_write_first), isLong = true)

    is WriterNotice.TooLong -> ToastWords(
        text = stringResource(R.string.journal_too_long, groupDigits(MAX_ENTRY_BODY), groupDigits(notice.count)),
        isLong = true,
    )

    is WriterNotice.Refused -> ToastWords(refusalText(notice.problem), isLong = true)

    is WriterNotice.Failed -> ToastWords(
        text = stringResource(if (notice.storageFull) UiR.string.ui_save_failed_full else UiR.string.ui_save_failed),
        isLong = true,
    )
}
