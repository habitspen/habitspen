package com.habitspen.feature.settings.data

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.habitspen.core.data.FileProblem
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.MissingData
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.refusalText
import com.habitspen.core.ui.saveFailedText
import com.habitspen.feature.settings.R

/** Why a picked file was refused, in today's app's words (04b §3, §5 and §7). */
@Composable
internal fun fileProblemText(problem: FileProblem): String = when (problem) {
    FileProblem.NotABackup -> stringResource(R.string.settings_not_a_backup)

    FileProblem.SourceFailed -> stringResource(R.string.settings_read_failed)

    FileProblem.Unreadable -> stringResource(R.string.settings_unreadable)

    FileProblem.NotCheckmarks -> stringResource(R.string.settings_not_checkmarks)

    FileProblem.NoCheckmarksInZip -> stringResource(R.string.settings_no_checkmarks_in_zip)

    FileProblem.UnknownColumns -> stringResource(R.string.settings_unknown_columns)

    is FileProblem.NoData -> stringResource(problem.what.sentence())

    is FileProblem.TooMany -> stringResource(
        R.string.settings_too_many,
        groupDigits(problem.max),
        stringResource(problem.what.plural()),
    )

    is FileProblem.NoRoom -> stringResource(R.string.settings_no_room, groupDigits(problem.neededMb))
}

/** The toast that says [notice]. */
@Composable
internal fun noticeWords(notice: DataNotice): ToastWords = when (notice) {
    DataNotice.BackupSaved -> ToastWords(stringResource(R.string.settings_saved))
    DataNotice.BackupUnchecked -> ToastWords(stringResource(R.string.settings_saved_unchecked), isLong = true)
    DataNotice.BackupFailed -> ToastWords(stringResource(R.string.settings_save_failed), isLong = true)
    DataNotice.HabitsSaved -> ToastWords(stringResource(R.string.settings_habits_csv_saved))
    DataNotice.JournalSaved -> ToastWords(stringResource(R.string.settings_journal_csv_saved))
    DataNotice.CsvFailed -> ToastWords(stringResource(R.string.settings_csv_failed), isLong = true)
    DataNotice.Restored -> ToastWords(stringResource(R.string.settings_restored))
    DataNotice.Imported -> ToastWords(stringResource(R.string.settings_import_done))
    DataNotice.ImportedNotSynced -> ToastWords(stringResource(R.string.settings_import_unsynced), isLong = true)
    DataNotice.ImportUnknown -> ToastWords(stringResource(R.string.settings_import_unknown), isLong = true)
    DataNotice.NoPicker -> ToastWords(stringResource(R.string.settings_no_picker), isLong = true)
    is DataNotice.ImportRefused -> ToastWords(fileProblemText(notice.problem), isLong = true)
    is DataNotice.DeleteFailed -> ToastWords(saveFailedText(notice.storageFull), isLong = true)
}

/** The line under the buttons after a restore that didn't happen. */
@Composable
internal fun restoreProblemText(problem: RestoreProblem): String = when (problem) {
    RestoreProblem.Failed -> stringResource(R.string.settings_restore_failed)
    is RestoreProblem.Refused -> fileProblemText(problem.problem)
}

/** The line in the import sheet after a file that wasn't taken in. */
@Composable
internal fun importErrorText(error: ImportError): String = when (error) {
    ImportError.Failed -> stringResource(R.string.settings_import_failed)
    is ImportError.Refused -> refusalText(error.problem)
    is ImportError.Said -> error.message
}

private fun MissingData.sentence(): Int = when (this) {
    MissingData.CSV_ROWS -> R.string.settings_no_csv_rows
    MissingData.HABIT_ROWS -> R.string.settings_no_habit_rows
    MissingData.JOURNAL_ROWS -> R.string.settings_no_journal_rows
    MissingData.CHECKMARK_ROWS -> R.string.settings_no_checkmark_rows
    MissingData.LOOP_HABITS -> R.string.settings_no_loop_habits
}

private fun CountedThing.plural(): Int = when (this) {
    CountedThing.CHECK_INS -> R.string.settings_things_check_ins
    CountedThing.JOURNAL_ENTRIES -> R.string.settings_things_journal_entries
    CountedThing.HABITS -> R.string.settings_things_habits
    CountedThing.ROUTINES -> R.string.settings_things_routines
    CountedThing.JOURNALS -> R.string.settings_things_journals
}
