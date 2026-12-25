package com.habitspen.feature.settings.data

import androidx.compose.runtime.Immutable
import com.habitspen.core.data.FileProblem
import com.habitspen.core.data.ImportMode
import com.habitspen.core.domain.limits.WriteProblem

/** The one long thing the Data page is busy with; while there is one, its buttons wait. */
internal enum class DataAction { SAVE_BACKUP, RESTORE, EXPORT_HABITS, EXPORT_JOURNAL, IMPORT, DELETE }

/** A window of Android the page asks for. */
internal enum class Pick { SAVE_BACKUP, SAVE_HABITS, SAVE_JOURNAL, OPEN_BACKUP, OPEN_IMPORT }

/** A window to open now; [suggestedName] is what a new file would be called. */
@Immutable
internal data class PickRequest(val pick: Pick, val suggestedName: String = "")

internal sealed interface DataQuestion {
    /** Whether the picked backup replaces what is on the phone. */
    data class Restore(val habits: Int, val routines: Int, val journalEntries: Int, val overLimits: Boolean) :
        DataQuestion

    /** Whether everything on the phone is deleted. */
    data object DeleteAll : DataQuestion
}

/** Why an import that was asked for wasn't taken in. */
internal sealed interface ImportError {
    data object Failed : ImportError

    data class Refused(val problem: WriteProblem) : ImportError

    /** The server's or the store's own sentence. */
    data class Said(val message: String) : ImportError
}

/** What the import sheet shows about the picked file. */
@Immutable
internal data class ImportPreview(
    val label: String,
    val routines: Int,
    val habits: Int,
    val checkIns: Int,
    val journals: Int,
    val journalEntries: Int,
    val skippedRows: Int,
    val mode: ImportMode = ImportMode.MERGE,
    /** **Replace all** was tapped once; the next tap does it. */
    val isConfirming: Boolean = false,
    val isImporting: Boolean = false,
    val error: ImportError? = null,
)

/** Something that happened and is said once. */
internal sealed interface DataNotice {
    data object BackupSaved : DataNotice

    data object BackupUnchecked : DataNotice

    data object BackupFailed : DataNotice

    data object HabitsSaved : DataNotice

    data object JournalSaved : DataNotice

    data object CsvFailed : DataNotice

    data object Restored : DataNotice

    data object Imported : DataNotice

    /** The account has it and the phone will catch up. */
    data object ImportedNotSynced : DataNotice

    /** No answer came back: it may have been imported (04c §6). */
    data object ImportUnknown : DataNotice

    data object NoPicker : DataNotice

    data class ImportRefused(val problem: FileProblem) : DataNotice

    data class DeleteFailed(val storageFull: Boolean) : DataNotice
}

/** Why a restore didn't happen; it stays under the buttons. */
internal sealed interface RestoreProblem {
    data object Failed : RestoreProblem

    data class Refused(val problem: FileProblem) : RestoreProblem
}

@Immutable
internal data class DataUiState(
    val busy: DataAction? = null,
    val pick: PickRequest? = null,
    val question: DataQuestion? = null,
    val import: ImportPreview? = null,
    val problem: RestoreProblem? = null,
    val notice: DataNotice? = null,
)

internal sealed interface DataEvent {
    /** One of the buttons that open a window of Android. */
    data class Start(val action: DataAction) : DataEvent

    /** The window of [DataUiState.pick] was asked for. */
    data object PickerShown : DataEvent

    /** The window came back; [uri] is null when it was closed. */
    data class Picked(val uri: String?) : DataEvent

    /** The phone has no app that could open the window. */
    data object NoPicker : DataEvent

    /** The answer to whether the backup replaces what is here. */
    data class Restore(val replace: Boolean) : DataEvent

    data object AskDelete : DataEvent

    data class Delete(val confirmed: Boolean) : DataEvent

    data class ChooseMode(val mode: ImportMode) : DataEvent

    data object ConfirmImport : DataEvent

    data object CancelImport : DataEvent

    data object NoticeShown : DataEvent
}
