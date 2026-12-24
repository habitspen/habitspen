package com.habitspen.feature.journal.tab

import com.habitspen.core.data.Change
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.JournalEntryEdit
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/** Everything the Journal tab and its sheets write to the store, one write after the other. */
internal class JournalTabWrites(
    private val store: HabitStore,
    private val session: MutableStateFlow<JournalSession>,
    private val scope: CoroutineScope,
) {
    /** The write asked for last. The next one waits for it. */
    private var last: Job? = null

    /** Writes what [event] asks for; [before] is the session as it was when it happened. */
    fun run(event: JournalEvent, before: JournalSession) {
        if (event is JournalEvent.Writing) write(event, before)
    }

    private fun write(event: JournalEvent.Writing, before: JournalSession) {
        when (event) {
            is JournalEvent.PickJournal -> after { store.settings.set(DeviceSetting.LastJournal(event.journal)) }
            JournalEvent.EditorSave -> (before.sheet as? OpenSheet.Editor)?.draft?.let(::save)
            JournalEvent.EditorDelete -> (before.sheet as? OpenSheet.Editor)?.draft?.id?.let(::delete)
            is JournalEvent.DeleteEntry -> deleteEntry(event.entry)
            is JournalEvent.MoveEntry -> moveEntry(event.entry, event.day)
            is JournalEvent.UndoDelete -> after { tell(store.journal.bringBack(event.entry)) { null } }
        }
    }

    private fun after(write: suspend () -> Unit) {
        val earlier = last
        last = scope.launch {
            earlier?.join()
            write()
        }
    }

    private fun save(draft: JournalDraft) {
        // No second tap counts until there is an answer.
        session.update { it.editing { copy(isBusy = true, problem = null) } }
        val name = draft.name.trimWhiteSpace()
        after {
            val id = draft.id
            val result = if (id == null) {
                store.journal.addJournal(name, draft.color)
            } else {
                store.journal.saveJournal(id, name, draft.color)
            }
            answered(result) { if (id == null) JournalNotice.Added(name) else JournalNotice.Saved }
        }
    }

    private fun delete(journal: JournalId) {
        session.update { it.editing { copy(isBusy = true, question = null) } }
        after { answered(store.journal.deleteJournal(journal)) { JournalNotice.Deleted(it.name) } }
    }

    private fun moveEntry(entry: JournalEntryId, day: LocalDate) = after {
        val moved = store.journal.saveEntry(entry, JournalEntryEdit(day = Change(day)))
        tell(moved) { JournalNotice.DateUpdated }
    }

    private fun deleteEntry(entry: JournalEntryId) {
        session.update { it.copy(sheet = null) }
        after { tell(store.journal.deleteEntry(entry)) { JournalNotice.EntryDeleted(it) } }
    }

    /** The editor's answer: saved closes it, refused stays with what is typed. */
    private fun <T> answered(result: WriteResult<T>, saved: (T) -> JournalNotice) {
        session.update {
            when (result) {
                is WriteResult.Saved -> it.copy(sheet = null).telling(saved(result.value))

                is WriteResult.Refused -> it.editing { copy(isBusy = false, problem = result.problem) }

                is WriteResult.Failed ->
                    it.editing { copy(isBusy = false) }.telling(JournalNotice.Failed(result.storageFull))

                WriteResult.Gone -> it.copy(sheet = null)
            }
        }
    }

    private fun <T> tell(result: WriteResult<T>, saved: (T) -> JournalNotice?) {
        val notice = when (result) {
            is WriteResult.Saved -> saved(result.value)
            is WriteResult.Refused -> JournalNotice.Refused(result.problem)
            is WriteResult.Failed -> JournalNotice.Failed(result.storageFull)
            WriteResult.Gone -> null
        } ?: return
        session.update { it.telling(notice) }
    }
}
