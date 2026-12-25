package com.habitspen.feature.tiles

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.reminders.RingPreview
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.feature.tiles.habit.HabitEditorViewModel
import com.habitspen.feature.tiles.routine.RoutineEditorViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import kotlin.test.assertIs

private val TODAY = LocalDate.of(2026, 12, 23)

internal class Editors(val scope: TestScope, val store: HabitStore, val clock: MutableClock) {
    // An unconfined dispatcher can't give away one worker, which both of these ask for.
    private val io = StandardTestDispatcher(scope.testScheduler)

    /** The real ones, over Robolectric's Android: only a test that runs there may ask for them. */
    val reminders: Reminders by lazy {
        Reminders(context = application(), store = store, clock = clock, scope = scope.backgroundScope, io = io)
    }
    val preview: RingPreview by lazy {
        RingPreview(context = application(), scope = scope.backgroundScope, io = io)
    }

    fun habitEditor(id: HabitId? = null, saved: SavedStateHandle = SavedStateHandle()): HabitEditorViewModel {
        val model = HabitEditorViewModel(store, clock, reminders, id, saved)
        collect(model.state)
        return model
    }

    fun routineEditor(id: RoutineId? = null, saved: SavedStateHandle = SavedStateHandle()): RoutineEditorViewModel {
        val model = RoutineEditorViewModel(store, reminders, preview, id, saved)
        collect(model.state)
        return model
    }

    fun collect(state: StateFlow<*>) {
        state.launchIn(scope.backgroundScope)
        settle()
    }

    fun settle() {
        scope.advanceUntilIdle()
    }

    fun snapshot(): Snapshot = assertIs<StoreState.Ready>(store.state.value).snapshot

    suspend fun addHabit(name: String, kind: HabitKind = HabitKind.CHECK): HabitId {
        val habit = NewHabit(name = name, kind = kind, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY)
        return assertIs<WriteResult.Saved<Habit>>(store.habits.add(habit)).value.id
    }
}

private fun application(): Context = RuntimeEnvironment.getApplication()

/**
 * Runs [body] with a guest's store on a temporary database, for the feature's ViewModels. The test
 * class sets the Main dispatcher and resets it after `runTest` has ended its collectors. With
 * [slowWrites] a write waits for `settle`, as it does on a slow phone.
 */
internal suspend fun editors(scope: TestScope, slowWrites: Boolean = false, body: suspend Editors.() -> Unit) {
    val clock = MutableClock(date = TODAY)
    val dispatcher = if (slowWrites) {
        StandardTestDispatcher(scope.testScheduler)
    } else {
        UnconfinedTestDispatcher(scope.testScheduler)
    }
    TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
        temp.store.open()
        temp.store.state.first { it is StoreState.Ready }
        temp.store.startGuest()
        Editors(scope = scope, store = temp.store, clock = clock).body()
    }
}
