package com.habitspen.feature.settings.data

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.ImportMode
import com.habitspen.core.data.ImportOutcome
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StageResult
import com.habitspen.core.data.Staged
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WipeReason
import com.habitspen.core.data.WriteResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Clock
import java.time.LocalDate

/**
 * The files of the **Data & sync** page (GU-02, DA-01): save and restore, the two CSV files, import,
 * and deleting everything. One of them at a time; turning the phone stops none. For an account an
 * import goes to the server, and there is no restore and no deleting.
 */
internal class DataViewModel(
    private val store: HabitStore,
    documents: Documents,
    private val clock: Clock,
    io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val files = FileWork(store, documents, io)
    private val mutable = MutableStateFlow(DataUiState())
    val state: StateFlow<DataUiState> = mutable.asStateFlow()

    // The window that is open. An answer nobody waits for, after Android ended the app, is dropped.
    private var awaiting: Pick? = null
    private var staged: Staged? = null

    fun onEvent(event: DataEvent) {
        when (event) {
            is DataEvent.Start -> start(event.action)
            DataEvent.PickerShown -> mutable.update { it.copy(pick = null) }
            is DataEvent.Picked -> picked(event.uri)
            DataEvent.NoPicker -> noPicker()
            is DataEvent.Restore -> answerRestore(event.replace)
            DataEvent.AskDelete -> askDelete()
            is DataEvent.Delete -> answerDelete(event.confirmed)
            is DataEvent.ChooseMode -> chooseMode(event.mode)
            DataEvent.ConfirmImport -> confirmImport()
            DataEvent.CancelImport -> cancelImport()
            DataEvent.NoticeShown -> mutable.update { it.copy(notice = null) }
        }
    }

    private fun start(action: DataAction) {
        val pick = when (action) {
            DataAction.SAVE_BACKUP -> Pick.SAVE_BACKUP
            DataAction.RESTORE -> Pick.OPEN_BACKUP
            DataAction.EXPORT_HABITS -> Pick.SAVE_HABITS
            DataAction.EXPORT_JOURNAL -> Pick.SAVE_JOURNAL
            DataAction.IMPORT -> Pick.OPEN_IMPORT
            DataAction.DELETE -> return
        }
        // A second tap while something runs is ignored.
        if (mutable.value.busy != null) return
        awaiting = pick
        mutable.update {
            it.copy(busy = action, pick = PickRequest(pick, nameFor(pick)), problem = null, notice = null)
        }
    }

    private fun nameFor(pick: Pick): String {
        val today = LocalDate.now(clock)
        return when (pick) {
            Pick.SAVE_BACKUP -> "habits-pen-backup-$today.json"
            Pick.SAVE_HABITS -> "habits-pen-entries-$today.csv"
            Pick.SAVE_JOURNAL -> "habits-pen-journal-$today.csv"
            Pick.OPEN_BACKUP, Pick.OPEN_IMPORT -> ""
        }
    }

    private fun picked(uri: String?) {
        val pick = awaiting ?: return
        awaiting = null
        if (uri == null) {
            finish()
            return
        }
        when (pick) {
            Pick.SAVE_BACKUP, Pick.SAVE_HABITS, Pick.SAVE_JOURNAL -> launchToEnd {
                finish(noticeOf(pick, files.save(uri, pick)))
            }

            Pick.OPEN_BACKUP -> viewModelScope.launch { askRestore(files.stage(uri, pick)) }

            Pick.OPEN_IMPORT -> viewModelScope.launch { preview(files.stage(uri, pick)) }
        }
    }

    /** Starts [work] at once and runs it to its end, also when the page is left meanwhile, as today's app does. */
    private fun launchToEnd(work: suspend () -> Unit) {
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { work() } }
    }

    private fun noticeOf(pick: Pick, outcome: SaveOutcome): DataNotice = when {
        outcome == SaveOutcome.FAILED -> if (pick == Pick.SAVE_BACKUP) DataNotice.BackupFailed else DataNotice.CsvFailed
        pick == Pick.SAVE_HABITS -> DataNotice.HabitsSaved
        pick == Pick.SAVE_JOURNAL -> DataNotice.JournalSaved
        outcome == SaveOutcome.UNCHECKED -> DataNotice.BackupUnchecked
        else -> DataNotice.BackupSaved
    }

    private fun finish(notice: DataNotice? = null) {
        mutable.update { it.copy(busy = null, pick = null, notice = notice) }
    }

    private fun noPicker() {
        awaiting = null
        finish(DataNotice.NoPicker)
    }

    private fun askRestore(result: StageResult) {
        when (result) {
            is StageResult.Refused -> mutable.update {
                it.copy(busy = null, problem = RestoreProblem.Refused(result.problem))
            }

            is StageResult.Ready -> {
                staged = result.staged
                val counts = result.staged.counts
                val question = DataQuestion.Restore(
                    habits = counts.habits,
                    routines = counts.routines,
                    journalEntries = counts.journalEntries,
                    overLimits = result.staged.overLimits,
                )
                mutable.update { it.copy(question = question) }
            }
        }
    }

    private fun answerRestore(replace: Boolean) {
        if (mutable.value.question !is DataQuestion.Restore) return
        val picked = staged ?: return
        staged = null
        mutable.update { it.copy(question = null) }
        launchToEnd {
            if (!replace) {
                store.backups.discard(picked)
                finish()
                return@launchToEnd
            }
            if (store.backups.restore(picked) is WriteResult.Saved) {
                finish(DataNotice.Restored)
            } else {
                mutable.update { it.copy(busy = null, problem = RestoreProblem.Failed) }
            }
        }
    }

    private fun preview(result: StageResult) {
        when (result) {
            is StageResult.Refused -> finish(DataNotice.ImportRefused(result.problem))

            is StageResult.Ready -> {
                staged = result.staged
                val counts = result.staged.counts
                val preview = ImportPreview(
                    label = result.staged.label,
                    routines = counts.routines,
                    habits = counts.habits,
                    checkIns = counts.entries,
                    journals = counts.journals,
                    journalEntries = counts.journalEntries,
                    skippedRows = result.staged.skippedRows,
                )
                mutable.update { it.copy(import = preview) }
            }
        }
    }

    private fun chooseMode(mode: ImportMode) {
        changeImport { if (it.isImporting) it else it.copy(mode = mode, isConfirming = false, error = null) }
    }

    private fun confirmImport() {
        val preview = mutable.value.import ?: return
        val picked = staged ?: return
        if (preview.isImporting) return
        if (preview.mode == ImportMode.REPLACE_ALL && !preview.isConfirming) {
            changeImport { it.copy(isConfirming = true, error = null) }
            return
        }
        changeImport { it.copy(isImporting = true, error = null) }
        val isAccount = (store.state.value as? StoreState.Ready)?.snapshot?.meta?.mode == Mode.SIGNED_IN
        launchToEnd { if (isAccount) importIntoAccount(picked, preview.mode) else importHere(picked, preview.mode) }
    }

    private suspend fun importHere(picked: Staged, mode: ImportMode) {
        when (val result = store.backups.apply(picked, mode)) {
            is WriteResult.Saved -> imported(DataNotice.Imported)
            is WriteResult.Refused -> notImported(ImportError.Refused(result.problem))
            is WriteResult.Failed, WriteResult.Gone -> notImported(ImportError.Failed)
        }
    }

    /** Sent once; an answer that never came closes the sheet, so it isn't sent again by mistake (04c §6). */
    private suspend fun importIntoAccount(picked: Staged, mode: ImportMode) {
        when (val outcome = store.backups.applyToAccount(picked, mode)) {
            is ImportOutcome.Imported -> imported(
                if (outcome.isSynced) DataNotice.Imported else DataNotice.ImportedNotSynced,
            )

            ImportOutcome.Unknown -> imported(DataNotice.ImportUnknown)

            is ImportOutcome.OverLimit -> notImported(ImportError.Refused(outcome.refusal))

            is ImportOutcome.Refused -> notImported(ImportError.Said(outcome.message))

            ImportOutcome.Gone -> notImported(ImportError.Failed)
        }
    }

    /** Closes the sheet: the picked file is used up. */
    private fun imported(notice: DataNotice) {
        staged = null
        mutable.update { it.copy(busy = null, import = null, notice = notice) }
    }

    private fun notImported(error: ImportError) {
        changeImport { it.copy(isImporting = false, error = error) }
    }

    private fun cancelImport() {
        if (mutable.value.import?.isImporting != false) return
        val picked = staged
        staged = null
        mutable.update { it.copy(busy = null, import = null) }
        if (picked != null) launchToEnd { store.backups.discard(picked) }
    }

    private fun changeImport(change: (ImportPreview) -> ImportPreview) {
        mutable.update { current -> current.copy(import = current.import?.let(change)) }
    }

    private fun askDelete() {
        if (mutable.value.busy == null) {
            mutable.update { it.copy(question = DataQuestion.DeleteAll, problem = null, notice = null) }
        }
    }

    private fun answerDelete(confirmed: Boolean) {
        val current = mutable.value
        // A save started from the card finishes before anything is deleted.
        if (current.question != DataQuestion.DeleteAll || (confirmed && current.busy != null)) return
        mutable.update { it.copy(question = null) }
        if (!confirmed) return
        mutable.update { it.copy(busy = DataAction.DELETE, notice = null) }
        launchToEnd {
            val result = store.wipe(WipeReason.DELETE_GUEST_DATA)
            finish(if (result is WriteResult.Failed) DataNotice.DeleteFailed(result.storageFull) else null)
        }
    }
}
