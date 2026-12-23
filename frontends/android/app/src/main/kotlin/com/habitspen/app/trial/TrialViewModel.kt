package com.habitspen.app.trial

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.scoring.perfectStreakOn
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.model.weekdayMonthDay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

private const val STOP_TIMEOUT_MS = 5_000L
private const val COMPLETE_VALUE = 100
private const val PERCENT_STEP = 10

/**
 * One habit row displayed on the Stage A trial screen (deleted in Stage B).
 */
internal data class TrialHabitRow(
    val id: HabitId,
    val name: String,
    val kind: HabitKind,
    val value: Int?,
    val streak: Int,
)

/**
 * Immutable UI state for the Stage A trial screen (stage-a.md §3 A7; deleted in Stage B).
 */
internal data class TrialUiState(
    val dateLabel: String = "",
    val canGoNext: Boolean = false,
    val score: Double? = null,
    val complete: Int = 0,
    val due: Int = 0,
    val perfectStreak: Int = 0,
    val habits: List<TrialHabitRow> = emptyList(),
    val draftName: String = "",
    val draftKind: HabitKind = HabitKind.CHECK,
    val refusalText: String? = null,
)

/**
 * User actions handled by [TrialViewModel].
 */
internal sealed interface TrialEvent {
    data object PreviousDay : TrialEvent
    data object NextDay : TrialEvent
    data object RefreshToday : TrialEvent
    data class DraftNameChanged(val value: String) : TrialEvent
    data object CycleKind : TrialEvent
    data object AddHabit : TrialEvent
    data class TickHabit(val habitId: HabitId) : TrialEvent
    data class ClearHabit(val habitId: HabitId) : TrialEvent
}

/**
 * ViewModel for the Stage A plain test screen (stage-a.md §2.3, §3 A7; deleted in Stage B).
 */
internal class TrialViewModel(private val store: HabitStore, private val clock: Clock) : ViewModel() {

    private val guestStartTriggered = AtomicBoolean(false)
    private val todayFlow = MutableStateFlow(LocalDate.now(clock))
    private val selectedDay = MutableStateFlow(LocalDate.now(clock))
    private val draft = MutableStateFlow(TrialDraft())

    val state: StateFlow<TrialUiState> = combine(
        flow = store.state,
        flow2 = todayFlow,
        flow3 = selectedDay,
        flow4 = draft,
    ) { storeState, today, pickedDay, currentDraft ->
        buildUiState(storeState, today, pickedDay, currentDraft)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = TrialUiState(),
    )

    fun onEvent(event: TrialEvent) {
        when (event) {
            TrialEvent.PreviousDay -> selectedDay.value = selectedDay.value.minusDays(1)
            TrialEvent.NextDay -> stepForwardDay()
            TrialEvent.RefreshToday -> refreshToday()
            is TrialEvent.DraftNameChanged -> draft.value = draft.value.copy(name = event.value, refusal = null)
            TrialEvent.CycleKind -> draft.value = draft.value.copy(kind = nextKind(draft.value.kind))
            TrialEvent.AddHabit -> addDraftHabit()
            is TrialEvent.TickHabit -> tickHabit(event.habitId)
            is TrialEvent.ClearHabit -> clearHabit(event.habitId)
        }
    }

    private fun buildUiState(
        storeState: StoreState,
        today: LocalDate,
        pickedDay: LocalDate,
        currentDraft: TrialDraft,
    ): TrialUiState {
        val day = if (pickedDay.isAfter(today)) today else pickedDay
        val dateLabel = weekdayMonthDay(day = day, today = today)
        val canGoNext = day.isBefore(today)
        val ready = storeState as? StoreState.Ready
            ?: return TrialUiState(
                dateLabel = dateLabel,
                canGoNext = canGoNext,
                draftName = currentDraft.name,
                draftKind = currentDraft.kind,
                refusalText = currentDraft.refusal,
            )
        val snapshot = ready.snapshot
        if (snapshot.meta.mode == Mode.SIGNED_OUT && guestStartTriggered.compareAndSet(false, true)) {
            viewModelScope.launch {
                store.startGuest()
            }
        }
        return snapshotToUiState(snapshot, day, dateLabel, canGoNext, currentDraft)
    }

    private fun snapshotToUiState(
        snapshot: Snapshot,
        day: LocalDate,
        dateLabel: String,
        canGoNext: Boolean,
        currentDraft: TrialDraft,
    ): TrialUiState {
        val view = snapshot.dayView(day)
        val streaksByHabit = snapshot.streaksOn(day)
        val runBefore = snapshot.perfectRunBefore(day)
        val perfectStreak = perfectStreakOn(view = view, runBefore = runBefore)
        val rows = snapshot.habits
            .filter { !it.isArchived }
            .map { habit ->
                TrialHabitRow(
                    id = habit.id,
                    name = habit.name,
                    kind = habit.kind,
                    value = snapshot.logs[habit.id]?.valueOn(day),
                    streak = streaksByHabit[habit.id]?.current ?: 0,
                )
            }
        return TrialUiState(
            dateLabel = dateLabel,
            canGoNext = canGoNext,
            score = view.totals.score,
            complete = view.totals.complete,
            due = view.totals.due,
            perfectStreak = perfectStreak,
            habits = rows,
            draftName = currentDraft.name,
            draftKind = currentDraft.kind,
            refusalText = currentDraft.refusal,
        )
    }

    private fun stepForwardDay() {
        val today = LocalDate.now(clock)
        todayFlow.value = today
        val next = selectedDay.value.plusDays(1)
        if (!next.isAfter(today)) {
            selectedDay.value = next
        }
    }

    private fun refreshToday() {
        val today = LocalDate.now(clock)
        val oldToday = todayFlow.value
        todayFlow.value = today
        if (selectedDay.value == oldToday || selectedDay.value.isAfter(today)) {
            selectedDay.value = today
        }
    }

    private fun addDraftHabit() {
        val trimmed = draft.value.name.trimWhiteSpace()
        if (trimmed.isEmpty()) return
        val kind = draft.value.kind
        val startDate = LocalDate.now(clock)
        viewModelScope.launch {
            val result = store.addHabit(
                NewHabit(
                    name = trimmed,
                    kind = kind,
                    weekdays = WeekdayMask.EVERY_DAY,
                    startDate = startDate,
                ),
            )
            when (result) {
                is WriteResult.Saved -> draft.value = draft.value.copy(name = "", refusal = null)
                is WriteResult.Refused -> draft.value = draft.value.copy(refusal = result.refusal::class.simpleName)
                is WriteResult.Failed -> draft.value = draft.value.copy(refusal = result.problem::class.simpleName)
                WriteResult.Gone -> draft.value = draft.value.copy(refusal = "Gone")
            }
        }
    }

    private fun tickHabit(habitId: HabitId) {
        val ready = store.state.value as? StoreState.Ready ?: return
        val habit = ready.snapshot.habits.firstOrNull { it.id == habitId } ?: return
        val day = currentActiveDay()
        val currentValue = ready.snapshot.logs[habitId]?.valueOn(day)
        val nextValue = nextTickValue(habit.kind, currentValue)
        viewModelScope.launch {
            store.logEntry(habit = habitId, day = day, value = nextValue)
        }
    }

    private fun clearHabit(habitId: HabitId) {
        val day = currentActiveDay()
        viewModelScope.launch {
            store.clearEntry(habit = habitId, day = day)
        }
    }

    private fun currentActiveDay(): LocalDate {
        val today = LocalDate.now(clock)
        return if (selectedDay.value.isAfter(today)) today else selectedDay.value
    }

    private fun nextKind(current: HabitKind): HabitKind = when (current) {
        HabitKind.CHECK -> HabitKind.PERCENT
        HabitKind.PERCENT -> HabitKind.AVOID
        HabitKind.AVOID -> HabitKind.CHECK
    }

    private fun nextTickValue(kind: HabitKind, currentValue: Int?): Int = when (kind) {
        HabitKind.CHECK, HabitKind.AVOID -> COMPLETE_VALUE

        HabitKind.PERCENT -> when {
            currentValue == null -> PERCENT_STEP
            currentValue >= COMPLETE_VALUE -> 0
            else -> minOf(a = currentValue + PERCENT_STEP, b = COMPLETE_VALUE)
        }
    }
}

private data class TrialDraft(
    val name: String = "",
    val kind: HabitKind = HabitKind.CHECK,
    val refusal: String? = null,
)
