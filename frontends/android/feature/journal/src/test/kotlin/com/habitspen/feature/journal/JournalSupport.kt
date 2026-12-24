package com.habitspen.feature.journal

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.NewJournalEntry
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.feature.journal.tab.JournalEvent
import com.habitspen.feature.journal.tab.JournalViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertIs

internal val TODAY: LocalDate = LocalDate.of(2026, 12, 23)

/** A guest's store on a temporary database, with the tab's ViewModel on it. */
internal class Journaling(val scope: TestScope, val store: HabitStore, val clock: MutableClock) {

    private var written = 0

    fun settle() {
        scope.advanceUntilIdle()
    }

    fun collect(state: StateFlow<*>) {
        state.launchIn(scope.backgroundScope)
        settle()
    }

    fun snapshot(): Snapshot = assertIs<StoreState.Ready>(store.state.value).snapshot

    /** The tab's ViewModel, collecting. The minute never turns over. */
    fun model(saved: SavedStateHandle = SavedStateHandle()): JournalViewModel {
        val model = JournalViewModel(
            store = store,
            clock = clock,
            saved = saved,
            minutes = flowOf(Unit),
            computeOn = UnconfinedTestDispatcher(scope.testScheduler),
        )
        collect(model.state)
        return model
    }

    fun send(model: JournalViewModel, vararg events: JournalEvent) {
        for (event in events) {
            model.onEvent(event)
            settle()
        }
    }

    suspend fun habit(name: String): HabitId {
        val new = NewHabit(name = name, kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY)
        return assertIs<WriteResult.Saved<Habit>>(store.habits.add(new)).value.id
    }

    suspend fun journal(name: String, color: PaletteColor = PaletteColor.BLUE): JournalId =
        assertIs<WriteResult.Saved<Journal>>(store.journal.addJournal(name, color)).value.id

    /** Writes [new] a minute after the one before it, so their order is the order written. */
    suspend fun entry(new: NewJournalEntry): JournalEntryId {
        clock.setDateTime(TODAY, LocalTime.of(9, 0).plusMinutes(written++.toLong()))
        return assertIs<WriteResult.Saved<JournalEntry>>(store.journal.addEntry(new)).value.id
    }

    suspend fun entry(body: String, day: LocalDate = TODAY, title: String = ""): JournalEntryId =
        entry(NewJournalEntry(day = day, body = body, title = title))
}

/**
 * Runs [body] on a guest's store. The test class sets the Main dispatcher and resets it after
 * `runTest` has ended its collectors.
 */
internal suspend fun journaling(scope: TestScope, body: suspend Journaling.() -> Unit) {
    val clock = MutableClock(date = TODAY)
    TempHabitStore.create(clock = clock, dispatcher = UnconfinedTestDispatcher(scope.testScheduler)).use { temp ->
        temp.store.open()
        temp.store.state.first { it is StoreState.Ready }
        temp.store.startGuest()
        Journaling(scope = scope, store = temp.store, clock = clock).body()
    }
}
