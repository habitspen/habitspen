package com.habitspen.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.StoreState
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
import java.time.LocalDateTime

private const val MINUTE_MS = 60_000L
private const val KEEP_COLLECTING_MS = 5_000L

/** Emits now and at the start of every minute: the day, the time zone or a Routine may be another. */
private fun minuteTicks(clock: Clock): Flow<Unit> = flow {
    while (true) {
        emit(Unit)
        delay(MINUTE_MS - clock.millis() % MINUTE_MS)
    }
}

/** The Today tab (`today_screen.dart`): one day's Tiles, its score, its week and its Routines. */
internal class TodayViewModel(
    store: HabitStore,
    private val clock: Clock,
    minutes: Flow<Unit> = minuteTicks(clock),
    computeOn: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {

    private val minuteSeen = MutableStateFlow(clock.millis() / MINUTE_MS)
    private val session = MutableStateFlow(TodaySession())
    private val writes = TodayWrites(store = store, session = session, scope = viewModelScope)

    val state: StateFlow<TodayUiState> =
        combine(store.state.filterIsInstance<StoreState.Ready>(), session, minutes, minuteSeen) { ready, now, _, _ ->
            val moment = LocalDateTime.now(clock)
            val day = now.picked ?: moment.toLocalDate()
            now.over(
                todayContent(
                    snapshot = ready.snapshot,
                    now = moment,
                    day = day,
                    monday = now.browsed ?: mondayOf(day),
                ),
            )
        }
            .flowOn(computeOn)
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(KEEP_COLLECTING_MS),
                initialValue = emptyToday(LocalDate.now(clock)),
            )

    fun onEvent(event: TodayEvent) {
        if (event == TodayEvent.CameIntoView) minuteSeen.value = clock.millis() / MINUTE_MS
        val today = LocalDate.now(clock)
        val before = session.value
        session.update { it.after(event, today) }
        writes.run(event = event, day = before.picked ?: today, today = today)
    }
}
