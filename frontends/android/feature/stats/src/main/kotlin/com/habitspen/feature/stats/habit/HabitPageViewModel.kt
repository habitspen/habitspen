package com.habitspen.feature.stats.habit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.clampTypedText
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.stats.minuteTicks
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

private const val KEEP_COLLECTING_MS = 5_000L
private const val MONTH = "habit_month"
private const val PICKED = "habit_picked"
private const val DRAFT = "habit_draft"

/** What the page holds that doesn't outlive the process. */
private data class Passing(val hasArrived: Boolean = false, val message: HabitMessage? = null)

/** The page of one habit (`habit_detail_screen.dart`): the month, the picked day and its note. */
// Reason: mapLatest drops the reading of records that newer writes have already replaced.
@OptIn(ExperimentalCoroutinesApi::class)
internal class HabitPageViewModel(
    private val habitId: HabitId,
    private val store: HabitStore,
    private val clock: Clock,
    private val saved: SavedStateHandle,
    minutes: Flow<Unit> = minuteTicks(clock),
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val passing = MutableStateFlow(Passing())
    private var isWriting = false
    private val snapshots: Flow<Snapshot> = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot }

    private val asked: Flow<HabitAsked> = combine(
        flow = minutes.map { LocalDate.now(clock) }.distinctUntilChanged(),
        flow2 = saved.getStateFlow<String?>(key = MONTH, initialValue = null),
        flow3 = saved.getStateFlow<String?>(key = PICKED, initialValue = null),
        flow4 = saved.getStateFlow<String?>(key = DRAFT, initialValue = null),
        flow5 = passing,
    ) { today, month, picked, draft, now ->
        HabitAsked(
            today = today,
            month = month?.let(YearMonth::parse),
            picked = picked?.let(LocalDate::parse),
            draft = draft,
            hasArrived = now.hasArrived,
            message = now.message,
        )
    }

    // Read from the database, so the head of the page doesn't wait for them.
    private val records: Flow<HabitRecords?> = snapshots
        .distinctUntilChanged { old, new ->
            old.notesRevision == new.notesRevision && old.journalRevision == new.journalRevision
        }
        .mapLatest<Snapshot, HabitRecords?> {
            HabitRecords(notes = store.reads.notesOf(habitId), entries = store.reads.journalEntriesOf(habitId))
        }
        .onStart { emit(null) }

    val state: StateFlow<HabitPageUiState> = combine(snapshots, asked, records) { snapshot, now, read ->
        habitPageState(snapshot = snapshot, habitId = habitId, asked = now, records = read)
    }
        .flowOn(computeOn)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS), HabitPageUiState.Reading)

    fun onEvent(event: HabitPageEvent) {
        when (event) {
            is HabitPageEvent.ShowMonth -> {
                show(event.month)
                pick(null)
            }

            is HabitPageEvent.PickDay -> pick(event.day.takeIf { it.toString() != saved.get<String>(PICKED) })

            is HabitPageEvent.ShowDay -> {
                show(YearMonth.from(event.day))
                pick(event.day)
            }

            HabitPageEvent.EditNote -> saved[DRAFT] = storedNote()

            is HabitPageEvent.TypeNote -> type(event.text)

            HabitPageEvent.SaveNote -> saveNote()

            HabitPageEvent.CancelNote -> saved[DRAFT] = null

            HabitPageEvent.Restore -> restore()

            HabitPageEvent.PageArrived -> passing.update { it.copy(hasArrived = true) }

            HabitPageEvent.MessageShown -> passing.update { it.copy(message = null) }
        }
    }

    private fun show(month: YearMonth) {
        // The current month isn't kept by name, so that it moves on at midnight on the 1st.
        saved[MONTH] = month.takeIf { it != YearMonth.now(clock) }?.toString()
    }

    private fun pick(day: LocalDate?) {
        saved[PICKED] = day?.toString()
        saved[DRAFT] = null
    }

    private fun type(text: String) {
        val before = saved.get<String>(DRAFT) ?: return
        saved[DRAFT] = clampTypedText(next = text, previous = before, softMax = MAX_NOTE, hardMax = MAX_NOTE)
    }

    private fun pickedDay(): LocalDate? = saved.get<String>(PICKED)?.let(LocalDate::parse)

    private fun storedNote(): String {
        val shown = state.value as? HabitPageUiState.Shown ?: return ""
        return shown.calendar.picked?.note.orEmpty()
    }

    /** Saves the typed note with the value the day has when this runs. */
    private fun saveNote() {
        val day = pickedDay() ?: return
        val note = saved.get<String>(DRAFT)?.trimWhiteSpace() ?: return
        write {
            val value = (store.state.value as? StoreState.Ready)?.snapshot?.logs?.get(habitId)?.valueOn(day)
            if (value == null) {
                // The day was cleared meanwhile: the field closes and nothing is saved.
                saved[DRAFT] = null
                return@write null
            }
            when (val result = store.logEntry(habit = habitId, day = day, value = value, note = note)) {
                is WriteResult.Saved -> {
                    saved[DRAFT] = null
                    if (note.isEmpty()) HabitMessage.NoteRemoved else HabitMessage.NoteSaved
                }

                is WriteResult.Refused -> HabitMessage.Refused(result.problem)

                is WriteResult.Failed -> HabitMessage.NotSaved(result.storageFull)

                WriteResult.Gone -> null
            }
        }
    }

    private fun restore() = write {
        when (val result = store.habits.restore(habitId)) {
            is WriteResult.Saved -> HabitMessage.Restored(result.value.name)
            is WriteResult.Refused -> HabitMessage.Refused(result.problem)
            is WriteResult.Failed -> HabitMessage.NotSaved(result.storageFull)
            WriteResult.Gone -> null
        }
    }

    /** One write at a time: a second tap while the first is under way does nothing. */
    private fun write(body: suspend () -> HabitMessage?) {
        if (isWriting) return
        isWriting = true
        viewModelScope.launch {
            val message = body()
            passing.update { it.copy(message = message) }
            isWriting = false
        }
    }
}
