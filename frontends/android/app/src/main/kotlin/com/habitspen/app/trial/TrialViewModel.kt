package com.habitspen.app.trial

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.domain.limits.SOFT_MAX_HABIT_NAME
import com.habitspen.core.domain.limits.clampTypedText
import com.habitspen.core.domain.scoring.perfectStreakOn
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.core.model.weekdayMonthDay
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate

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
internal class TrialViewModel(private val store: HabitStore, private val clock: Clock, default: CoroutineDispatcher) :
    ViewModel() {

    private var lastEdit: Job? = null
    private val todayFlow = MutableStateFlow(LocalDate.now(clock))
    private val selectedDay = MutableStateFlow(todayFlow.value)
    private val draft = MutableStateFlow(TrialDraft())

    private val figures = combine(
        flow = store.state,
        flow2 = todayFlow,
        flow3 = selectedDay,
    ) { state, today, picked ->
        val snapshot = (state as? StoreState.Ready)?.snapshot
        when (snapshot?.meta?.mode) {
            null -> TrialUiState()

            Mode.SIGNED_OUT -> {
                store.startGuest()
                TrialUiState()
            }

            Mode.GUEST -> snapshotToUiState(snapshot, minOf(a = picked, b = today), today)
        }
    }.flowOn(default)

    val state: StateFlow<TrialUiState> = combine(figures, draft) { day, current ->
        day.copy(draftName = current.name, draftKind = current.kind, refusalText = current.refusal)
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
            is TrialEvent.DraftNameChanged -> changeName(event.value)
            TrialEvent.CycleKind -> draft.value = draft.value.copy(kind = nextKind(draft.value.kind), saving = false)
            TrialEvent.AddHabit -> addDraftHabit()
            is TrialEvent.TickHabit -> editEntry(event.habitId, clear = false)
            is TrialEvent.ClearHabit -> editEntry(event.habitId, clear = true)
        }
    }

    private fun snapshotToUiState(snapshot: Snapshot, day: LocalDate, today: LocalDate): TrialUiState {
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
            dateLabel = weekdayMonthDay(day, today),
            canGoNext = day.isBefore(today),
            score = view.totals.score,
            complete = view.totals.complete,
            due = view.totals.due,
            perfectStreak = perfectStreak,
            habits = rows,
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

    private fun changeName(value: String) {
        val name = clampTrialName(next = value, previous = draft.value.name)
        if (name != draft.value.name) draft.value = TrialDraft(name = name, kind = draft.value.kind)
    }

    private fun addDraftHabit() {
        val trimmed = draft.value.name.trimWhiteSpace()
        if (trimmed.isEmpty() || draft.value.saving) return
        val ready = store.state.value as? StoreState.Ready ?: return
        if (ready.snapshot.meta.mode != Mode.GUEST) return
        val submitted = draft.value.copy(saving = true)
        draft.value = submitted
        val startDate = LocalDate.now(clock)
        viewModelScope.launch {
            val result = store.habits.add(
                NewHabit(
                    name = trimmed,
                    kind = submitted.kind,
                    weekdays = WeekdayMask.EVERY_DAY,
                    startDate = startDate,
                ),
            )
            if (draft.value === submitted) {
                draft.value = if (result is WriteResult.Saved) {
                    TrialDraft(kind = submitted.kind)
                } else {
                    submitted.copy(saving = false, refusal = result.problemName())
                }
            }
        }
    }

    private fun editEntry(habitId: HabitId, clear: Boolean) {
        val day = currentActiveDay()
        val previous = lastEdit
        lastEdit = viewModelScope.launch {
            previous?.join()
            val ready = store.state.value as? StoreState.Ready ?: return@launch
            val habit = ready.snapshot.habits.firstOrNull { it.id == habitId } ?: return@launch
            val result = if (clear) {
                store.clearEntry(habitId, day)
            } else {
                val current = ready.snapshot.logs[habitId]?.valueOn(day)
                store.logEntry(habitId, day, nextTickValue(habit.kind, current))
            }
            draft.value = draft.value.copy(refusal = result.problemName())
        }
    }

    private fun WriteResult<*>.problemName(): String? = when (this) {
        is WriteResult.Saved -> null
        is WriteResult.Refused -> problem::class.simpleName
        is WriteResult.Failed -> problem::class.simpleName
        WriteResult.Gone -> WriteResult.Gone::class.simpleName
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
    val saving: Boolean = false,
)

internal fun clampTrialName(next: String, previous: String): String =
    clampTypedText(next = next, previous = previous, softMax = SOFT_MAX_HABIT_NAME, hardMax = MAX_HABIT_NAME)
