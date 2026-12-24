package com.habitspen.feature.tiles.tab

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.minuteOfDay
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime

private const val MINUTE_MS = 60_000L
private const val KEEP_COLLECTING_MS = 5_000L
private const val KEY_SEGMENT = "segment"

/** Emits now and then at the start of every minute, for "Starts in 25 min". */
private fun minuteTicks(clock: Clock): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MS - clock.millis() % MINUTE_MS)
    }
}

/**
 * The Tiles tab (`habits_screen.dart`): habits in their Groups, Routines, today's timeline, Group
 * mode and Reorder.
 */
internal class TilesViewModel(
    store: HabitStore,
    private val clock: Clock,
    saved: SavedStateHandle,
    minutes: Flow<Unit> = minuteTicks(clock),
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val minuteSeen = MutableStateFlow(clock.millis() / MINUTE_MS)
    private val session = MutableStateFlow(
        TilesSession(segment = TilesSegment.entries[saved[KEY_SEGMENT] ?: 0]),
    )
    private val writes = TilesWrites(store = store, session = session, scope = viewModelScope)
    private val keep = { segment: TilesSegment -> saved[KEY_SEGMENT] = segment.ordinal }

    val state: StateFlow<TilesUiState> =
        combine(store.state.filterIsInstance<StoreState.Ready>(), session, minutes, minuteSeen) { ready, now, _, _ ->
            val content = tilesContent(
                snapshot = ready.snapshot,
                today = LocalDate.now(clock),
                minute = LocalTime.now(clock).minuteOfDay,
            )
            now.over(content, ready.snapshot)
        }
            .flowOn(computeOn)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS), TilesUiState())

    fun onEvent(event: TilesEvent) {
        val before = session.value
        if (before.isTooLate(event)) return
        if (event is TilesEvent.Show) keep(event.segment)
        if (event == TilesEvent.CameIntoView) minuteSeen.value = clock.millis() / MINUTE_MS
        session.update { it.after(event) }
        writes.run(event = event, before = before, today = LocalDate.now(clock))
    }
}
