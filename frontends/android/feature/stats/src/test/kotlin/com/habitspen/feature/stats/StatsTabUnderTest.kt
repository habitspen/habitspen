package com.habitspen.feature.stats

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.LocalTime
import kotlin.test.assertIs

/** The Stats tab in view, over a store of its own, with a clock and a minute hand a test moves. */
internal class StatsTabUnderTest(
    val store: HabitStore,
    val scope: TestScope,
    val model: StatsViewModel,
    val saved: SavedStateHandle,
    val clock: MutableClock,
    private val minutes: MutableStateFlow<Int>,
    /** Keeps the tab's state being worked out, as a screen that shows it does. */
    val watched: SharedFlow<StatsUiState>,
) {
    val shown: StatsUiState.Shown get() = assertIs<StatsUiState.Shown>(model.state.value)

    fun send(event: StatsEvent) {
        model.onEvent(event)
        settle()
    }

    fun settle() {
        scope.advanceUntilIdle()
    }

    /** The next minute has begun. */
    fun tick() {
        minutes.value++
        settle()
    }

    /** A check habit for every day that started [ago] days before today. */
    suspend fun add(name: String, ago: Long) {
        store.habits.add(
            NewHabit(
                name = name,
                kind = HabitKind.CHECK,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = TODAY.minusDays(ago),
            ),
        )
        settle()
    }
}

// Reason: setMain and advanceUntilIdle are the test library's way to drive the main dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
internal fun onStatsTab(body: suspend StatsTabUnderTest.() -> Unit) {
    val dispatcher = StandardTestDispatcher()
    val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    val saved = SavedStateHandle()
    val minutes = MutableStateFlow(0)
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
                temp.store.open()
                temp.store.state.first { it is StoreState.Ready }
                temp.store.startGuest()
                val model = StatsViewModel(
                    store = temp.store,
                    clock = clock,
                    saved = saved,
                    minutes = minutes.map {},
                    computeOn = dispatcher,
                )
                val watched = model.state.shareIn(scope = backgroundScope, started = SharingStarted.Eagerly)
                model.onEvent(StatsEvent.InView(true))
                advanceUntilIdle()
                StatsTabUnderTest(temp.store, this, model, saved, clock, minutes, watched).body()
            }
        }
    } finally {
        Dispatchers.resetMain()
    }
}
