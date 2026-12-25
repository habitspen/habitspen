package com.habitspen.feature.journal.tab

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.JournalRow
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate

private const val MINUTE_MS = 60_000L
private const val KEEP_COLLECTING_MS = 5_000L
private const val SEARCH_AFTER_MS = 150L

/** Emits now and at the start of every minute: "Today" may have become "Yesterday". */
private fun minuteTicks(clock: Clock): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MS - clock.millis() % MINUTE_MS)
    }
}

/** The Journal tab (`journal_screen.dart`): its list, search and filters, and the sheets over it. */
// Reason: a newer read replaces the one before it (transformLatest).
@OptIn(ExperimentalCoroutinesApi::class)
internal class JournalViewModel(
    private val store: HabitStore,
    private val clock: Clock,
    private val saved: SavedStateHandle,
    minutes: Flow<Unit> = minuteTicks(clock),
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val session = MutableStateFlow(saved.restoredSession())
    private val writes = JournalTabWrites(store = store, session = session, scope = viewModelScope)

    private val snapshots = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot }

    /** Read again only when an entry or a journal changed; a read that fails keeps the old list. */
    private val rows: Flow<List<JournalRow>> = snapshots.distinctUntilChangedBy { it.journalRevision }
        .transformLatest {
            flow {
                emit(
                    store.reads.journalRows(),
                )
            }.catch { cannotRead() }.collect { read -> emit(read) }
        }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS), replay = 1)

    /** What the search found, or null while nothing is searched for. */
    private val hits: Flow<Set<JournalEntryId>?> =
        combine(session.map { it.search.text.trimWhiteSpace() }.distinctUntilChanged(), rows) { words, _ -> words }
            .transformLatest { words ->
                if (words.isEmpty()) {
                    emit(null)
                } else {
                    delay(SEARCH_AFTER_MS)
                    flow { emit(store.reads.searchJournal(words)) }.catch { cannotRead() }.collect { emit(it) }
                }
            }

    private val picks: Flow<Picks> = combine(
        session.map { Picks(mood = it.mood, link = it.link, tag = it.tag) }.distinctUntilChanged(),
        hits,
    ) { picked, found -> picked.copy(hits = found) }.distinctUntilChanged()

    private val books: Flow<JournalBook> = combine(
        snapshots,
        rows,
        minutes.map { LocalDate.now(clock) }.distinctUntilChanged(),
    ) { snapshot, entries, today -> JournalBook(snapshot = snapshot, rows = entries, today = today, clock = clock) }

    private val list: Flow<JournalList> = combine(books, picks) { book, picked -> book.list(picked) }

    /** The entry whose sheet is open, read again when one changes. A gone one closes the sheet. */
    private val opened: Flow<EntryView?> = combine(
        session.map { (it.sheet as? OpenSheet.Entry)?.id }.distinctUntilChanged(),
        snapshots,
    ) { id, snapshot -> id to snapshot }
        .distinctUntilChangedBy { (id, snapshot) ->
            Triple(
                first = id,
                second = snapshot.journalRevision,
                third = snapshot.revision,
            )
        }
        .transformLatest { (id, snapshot) ->
            flow { emit(id?.let { open(it, snapshot) }) }.catch { cannotRead() }.collect { emit(it) }
        }

    val state: StateFlow<JournalUiState> = combine(
        snapshots,
        // The header shows before the entries are read.
        flow {
            emit(null)
            list.collect { emit(it) }
        },
        session,
        // Nothing waits for an entry to be read.
        opened.onStart { emit(null) },
    ) { snapshot, read, now, entry -> journalState(snapshot, read, now, entry) }
        .flowOn(computeOn)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS), JournalUiState())

    fun onEvent(event: JournalEvent) {
        val before = session.value
        val editor = (before.sheet as? OpenSheet.Editor)?.draft
        // An editor that waits for its answer takes no more taps.
        if (editor?.isBusy == true && event !is JournalEvent.NoticeShown) return
        when {
            event is JournalEvent.OpenEditor -> openEditor(event)
            event == JournalEvent.EditorClose -> closeEditor(editor)
            else -> session.update { it.after(event) }
        }
        saved.keep(session.value)
        writes.run(event = event, before = before)
    }

    private fun openEditor(event: JournalEvent.OpenEditor) {
        val journal = snapshot()?.journals?.firstOrNull { it.id == event.journal }
        val draft = if (journal == null) {
            JournalDraft(id = null)
        } else {
            JournalDraft(id = journal.id, name = journal.name, color = journal.color)
        }
        session.update { it.copy(sheet = OpenSheet.Editor(draft)) }
    }

    /** A question goes first; then a changed editor asks before it closes. */
    private fun closeEditor(draft: JournalDraft?) {
        if (draft == null) return
        session.update { now ->
            when {
                draft.question != null -> now.editing { copy(question = null) }
                isDirty(draft, snapshot()) -> now.editing { copy(question = EditorQuestion.DISCARD) }
                else -> now.copy(sheet = null)
            }
        }
    }

    /** The entry as its sheet shows it, or null and no sheet once it is gone. */
    private suspend fun open(id: JournalEntryId, snapshot: Snapshot): EntryView? {
        val entry = store.reads.journalEntry(id)
        if (entry != null) return entryView(snapshot, entry, clock)
        session.update { if ((it.sheet as? OpenSheet.Entry)?.id == id) it.copy(sheet = null) else it }
        saved.keep(session.value)
        return null
    }

    private fun cannotRead() {
        session.update { it.telling(JournalNotice.Failed(storageFull = false)) }
    }

    private fun snapshot(): Snapshot? = (store.state.value as? StoreState.Ready)?.snapshot
}
