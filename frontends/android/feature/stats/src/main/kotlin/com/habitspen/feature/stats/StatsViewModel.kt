package com.habitspen.feature.stats

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.feature.stats.figures.MoodSummary
import com.habitspen.feature.stats.figures.StatsRange
import com.habitspen.feature.stats.figures.moodSummary
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth

private const val MINUTE_MS = 60_000L
private const val KEEP_COLLECTING_MS = 5_000L
private const val RANGE = "stats_range"
private const val MONTH = "stats_month"

/** Emits now and at the start of every minute: the day or the time zone may be another. */
internal fun minuteTicks(clock: Clock): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MS - clock.millis() % MINUTE_MS)
    }
}

/** The Stats tab (`stats_screen.dart`): the range and month chosen, and the figures for them. */
// Reason: flatMapLatest and mapLatest drop the work for a view or a range that was left.
@OptIn(ExperimentalCoroutinesApi::class)
internal class StatsViewModel(
    store: HabitStore,
    private val clock: Clock,
    private val saved: SavedStateHandle,
    minutes: Flow<Unit> = minuteTicks(clock),
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val inView = MutableStateFlow(false)
    private val picked = MutableStateFlow<LocalDate?>(null)
    private val today: Flow<LocalDate> = minutes.map { LocalDate.now(clock) }.distinctUntilChanged()
    private val snapshots: Flow<Snapshot> = store.state.filterIsInstance<StoreState.Ready>().map { it.snapshot }

    private val asked: Flow<StatsAsked> = combine(
        flow = today,
        flow2 = saved.getStateFlow(key = RANGE, initialValue = StatsRange.MONTH.name),
        flow3 = saved.getStateFlow<String?>(MONTH, null),
        flow4 = picked,
    ) { day, range, month, pickedDay ->
        StatsAsked(day, StatsRange.valueOf(range), month?.let(YearMonth::parse), pickedDay)
    }

    // The journal is read from the database, so it follows the rest of the tab.
    private val moods: Flow<MoodSummary?> = combine(snapshots, asked) { snapshot, now ->
        MoodQuestion(snapshot.revision, now.today, now.range)
    }
        .distinctUntilChanged()
        .mapLatest<MoodQuestion, MoodSummary?> { moodSummary(store.reads.moodFigures(it.today, it.range.days)) }
        .onStart { emit(null) }

    val state: StateFlow<StatsUiState> = inView
        .flatMapLatest { isShown ->
            if (isShown) combine(snapshots, asked, moods, ::statsState).flowOn(computeOn) else emptyFlow()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS), StatsUiState.Reading)

    fun onEvent(event: StatsEvent) {
        when (event) {
            is StatsEvent.InView -> inView.value = event.isShown
            is StatsEvent.PickRange -> saved[RANGE] = event.range.name
            is StatsEvent.ShowMonth -> showMonth(event.month)
            is StatsEvent.PickDay -> picked.update { if (it == event.day) null else event.day }
        }
    }

    private fun showMonth(month: YearMonth) {
        picked.value = null
        // The current month isn't kept by name, so that it moves on at midnight on the 1st.
        saved[MONTH] = month.takeIf { it != YearMonth.now(clock) }?.toString()
    }

    private data class MoodQuestion(val revision: Long, val today: LocalDate, val range: StatsRange)
}
