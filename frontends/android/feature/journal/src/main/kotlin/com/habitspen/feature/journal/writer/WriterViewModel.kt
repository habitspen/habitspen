package com.habitspen.feature.journal.writer

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.journal.navigation.JournalWriterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.Clock
import java.time.LocalDate
import kotlin.random.Random

private const val KEEP_COLLECTING_MS = 5_000L
private const val KEY_DRAFT = "writer.draft"

/** The writer (J-05, J-06): a new entry, or the one [key] names. */
internal class WriterViewModel(
    private val store: HabitStore,
    private val clock: Clock,
    private val key: JournalWriterKey,
    private val saved: SavedStateHandle,
    private val random: Random = Random.Default,
) : ViewModel() {

    private val session = MutableStateFlow(WriterSession())
    private val isNew = key.entryId == null

    val state: StateFlow<WriterUiState> = combine(store.state, session, ::stateOf).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS),
        initialValue = stateOf(store.state.value, session.value),
    )

    init {
        viewModelScope.launch {
            val snapshot = store.state.filterIsInstance<StoreState.Ready>().first().snapshot
            val id = key.entryId
            if (id == null) {
                open(snapshot, entry = null)
            } else {
                flow { emit(store.reads.journalEntry(JournalEntryId(id))) }
                    .catch {
                        val failed = WriterNotice.Failed(storageFull = false)
                        session.update { now -> now.telling(failed).copy(isDone = true) }
                    }
                    // Gone before it was read: there is nothing to edit.
                    .collect { entry ->
                        if (entry == null) session.update { it.copy(isDone = true) } else open(snapshot, entry)
                    }
            }
        }
    }

    fun onEvent(event: WriterEvent) {
        val now = session.value
        if (now.isDone && event !is WriterEvent.NoticeShown) return
        if (event is WriterEvent.Ask) answer(event) else session.update { it.after(event) }
        keep()
    }

    private fun answer(event: WriterEvent.Ask) {
        when (event) {
            WriterEvent.Save -> save()
            WriterEvent.Cancel -> cancel()
            WriterEvent.Back -> back()
            is WriterEvent.AddPrompt -> addPrompt(event.text)
            is WriterEvent.DeletePrompt -> viewModelScope.launch { store.journal.deletePrompt(event.prompt) }
        }
    }

    private fun open(snapshot: Snapshot, entry: JournalEntry?) {
        val opened = entry?.toDraft() ?: newDraft(snapshot)
        val kept = saved.get<String>(KEY_DRAFT)?.let { Json.decodeFromString<WriterDraft>(it) }
        session.update {
            it.copy(
                draft = kept ?: opened,
                opened = opened,
                writtenAt = entry?.entryAt,
                source = entry?.sourceLabel.orEmpty(),
                promptStart = random.nextInt(allPrompts(snapshot).size),
            )
        }
    }

    /** A new entry: for the day and journal asked for, else today's in the main journal. */
    private fun newDraft(snapshot: Snapshot): WriterDraft = WriterDraft(
        day = key.day ?: LocalDate.now(clock).toString(),
        journal = key.journalId,
        habit = key.habitId,
    ).inStore(snapshot)

    private fun cancel() {
        session.update { if (stateOf(store.state.value, it).isDirty) it.copy(asksToDiscard = true) else it.done() }
    }

    /** Back closes the card first, then an open panel, then the sheet. */
    private fun back() {
        session.update {
            when {
                it.asksToDiscard -> it.copy(asksToDiscard = false)
                it.panel != WriterPanel.NONE -> it.copy(panel = WriterPanel.NONE)
                stateOf(store.state.value, it).isDirty -> it.copy(asksToDiscard = true)
                else -> it.done()
            }
        }
    }

    private fun WriterSession.done(): WriterSession = copy(isDone = true)

    private fun save() {
        val now = session.value
        val snapshot = (store.state.value as? StoreState.Ready)?.snapshot
        val draft = now.draft
        val opened = now.opened
        if (now.isSaving || snapshot == null || draft == null || opened == null) return
        val length = draft.body.trimWhiteSpace().codePointLength()
        val refused = when {
            length == 0 -> WriterNotice.EmptyBody
            length > MAX_ENTRY_BODY -> WriterNotice.TooLong(length)
            else -> null
        }
        if (refused != null) {
            session.update { it.telling(refused) }
            return
        }
        // No second tap counts until there is an answer.
        session.update { it.copy(isSaving = true) }
        viewModelScope.launch { write(draft = draft.inStore(snapshot), opened = opened.inStore(snapshot)) }
    }

    private suspend fun write(draft: WriterDraft, opened: WriterDraft) {
        val id = key.entryId
        val result = if (id == null) {
            store.journal.addEntry(draft.toNewEntry())
        } else {
            store.journal.saveEntry(JournalEntryId(id), draft.toEdit(opened))
        }
        session.update {
            when (result) {
                is WriteResult.Saved ->
                    it.telling(if (id == null) WriterNotice.Saved else WriterNotice.Updated).done()

                is WriteResult.Refused -> it.telling(WriterNotice.Refused(result.problem)).copy(isSaving = false)

                is WriteResult.Failed -> it.telling(WriterNotice.Failed(result.storageFull)).copy(isSaving = false)

                WriteResult.Gone -> it.done()
            }
        }
    }

    private fun addPrompt(text: String) {
        if (text.trimWhiteSpace().isEmpty()) return
        viewModelScope.launch {
            val result = store.journal.addPrompt(text)
            session.update {
                when (result) {
                    is WriteResult.Saved -> it.copy(promptProblem = null, promptsAdded = it.promptsAdded + 1)
                    is WriteResult.Refused -> it.copy(promptProblem = result.problem)
                    is WriteResult.Failed -> it.telling(WriterNotice.Failed(result.storageFull))
                    WriteResult.Gone -> it
                }
            }
        }
    }

    private fun stateOf(storeState: StoreState, session: WriterSession): WriterUiState =
        writerState((storeState as? StoreState.Ready)?.snapshot, session, isNew, clock)

    private fun keep() {
        session.value.draft?.let { saved[KEY_DRAFT] = Json.encodeToString(it) }
    }
}
