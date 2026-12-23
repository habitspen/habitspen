package com.habitspen.core.testingandroid

import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.ZoneOffset

private const val COMPLETE_VALUE = 100
private const val HALF_VALUE = 50
private const val SAMPLE_YEAR = 2026
private const val SAMPLE_MONTH = 12
private const val SAMPLE_DAY = 23
private const val START_OFFSET_DAYS = 7L

/**
 * Builds a deterministic, real [Snapshot] backed by a temporary SQLite database for UI and
 * screenshot tests (stage-b.md §2).
 */
public suspend fun sampleSnapshot(
    dispatcher: CoroutineDispatcher,
    today: LocalDate = LocalDate.of(SAMPLE_YEAR, SAMPLE_MONTH, SAMPLE_DAY),
): Snapshot {
    val clock = MutableClock(date = today, zone = ZoneOffset.UTC)
    return TempHabitStore.create(clock = clock, dispatcher = dispatcher).use { temp ->
        val store = temp.store
        store.open()
        store.state.first { it is StoreState.Ready }
        store.startGuest()
        val habits = listOf(
            NewHabit(
                name = "Morning run",
                kind = HabitKind.CHECK,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = today.minusDays(START_OFFSET_DAYS),
                importance = Importance.HIGH,
                color = ColorKey.ORANGE,
                icon = IconKey("run"),
            ),
            NewHabit(
                name = "Read 20 pages",
                kind = HabitKind.PERCENT,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = today.minusDays(START_OFFSET_DAYS),
                importance = Importance.MEDIUM,
                color = ColorKey.BLUE,
                icon = IconKey("book"),
                tileSize = TileSize.WIDE,
            ),
            NewHabit(
                name = "No phone in bed",
                kind = HabitKind.AVOID,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = today.minusDays(START_OFFSET_DAYS),
                importance = Importance.LOW,
                color = ColorKey.MAGENTA,
                icon = IconKey("phone"),
            ),
        )
        for (habit in habits) {
            store.habits.add(habit)
        }
        val ready = store.state.value as StoreState.Ready
        store.logEntry(ready.snapshot.habits[0].id, today, COMPLETE_VALUE)
        store.logEntry(ready.snapshot.habits[1].id, today, HALF_VALUE)
        (store.state.value as StoreState.Ready).snapshot
    }
}
