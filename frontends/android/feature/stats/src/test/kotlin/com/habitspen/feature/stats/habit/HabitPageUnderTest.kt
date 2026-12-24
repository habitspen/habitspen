package com.habitspen.feature.stats.habit

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertIs

internal val NOW: LocalDate = LocalDate.of(2026, 11, 25)

/** The page of one habit, *Read*, that started 40 days before [NOW], over a store of its own. */
internal class HabitPageUnderTest(
    val store: HabitStore,
    val scope: TestScope,
    val model: HabitPageViewModel,
    val habit: Habit,
    /** Keeps the page's state being worked out, as a screen that shows it does. */
    val watched: SharedFlow<HabitPageUiState>,
) {
    val shown: HabitPageUiState.Shown get() = assertIs<HabitPageUiState.Shown>(model.state.value)

    fun send(event: HabitPageEvent) {
        model.onEvent(event)
        settle()
    }

    fun settle() {
        scope.advanceUntilIdle()
    }

    /** Logs the day [ago] days before today. */
    suspend fun log(ago: Long, value: Int = 100, note: String? = null) {
        store.logEntry(habit = habit.id, day = NOW.minusDays(ago), value = value, note = note)
        settle()
    }
}

// Reason: setMain and advanceUntilIdle are the test library's way to drive the main dispatcher.
@OptIn(ExperimentalCoroutinesApi::class)
internal fun onHabitPage(body: suspend HabitPageUnderTest.() -> Unit) {
    val dispatcher = StandardTestDispatcher()
    val clock = MutableClock(date = NOW, time = LocalTime.NOON)
    Dispatchers.setMain(dispatcher)
    try {
        runTest(dispatcher) {
            TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
                temp.store.open()
                temp.store.state.first { it is StoreState.Ready }
                temp.store.startGuest()
                val added = temp.store.habits.add(
                    NewHabit(
                        name = "Read",
                        kind = HabitKind.CHECK,
                        weekdays = WeekdayMask.EVERY_DAY,
                        startDate = NOW.minusDays(40),
                    ),
                )
                val habit = assertIs<WriteResult.Saved<Habit>>(added).value
                val model = HabitPageViewModel(
                    habitId = habit.id,
                    store = temp.store,
                    clock = clock,
                    saved = SavedStateHandle(),
                    minutes = flowOf(Unit),
                    computeOn = dispatcher,
                )
                val watched = model.state.shareIn(scope = backgroundScope, started = SharingStarted.Eagerly)
                advanceUntilIdle()
                HabitPageUnderTest(temp.store, this, model, habit, watched).body()
            }
        }
    } finally {
        Dispatchers.resetMain()
    }
}
