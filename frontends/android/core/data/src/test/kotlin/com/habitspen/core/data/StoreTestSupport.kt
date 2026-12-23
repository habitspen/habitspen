package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertIs

internal const val DEFAULT_TEST_BUDGET_BYTES: Long = 16L * 1024L * 1024L

internal fun testClock(day: LocalDate = LocalDate.of(2026, 6, 30)): MutableClock =
    MutableClock(date = day, zone = ZoneOffset.UTC)

internal suspend fun openStore(
    db: HabitsDb,
    writer: CoroutineDispatcher,
    clock: MutableClock = testClock(),
    budgetBytes: Long = DEFAULT_TEST_BUDGET_BYTES,
    figuresHooks: FiguresHooks = FiguresHooks(),
    stepHooks: StoreStepHooks = StoreStepHooks(),
): HabitStore {
    val store = HabitStore(
        db = db,
        clock = clock,
        writer = writer,
        figureBudgetBytes = budgetBytes,
        figuresHooks = figuresHooks,
        idGenerator = { java.util.UUID.randomUUID().toString() },
        stepHooks = stepHooks,
    )
    store.open()
    val state = store.state.first { it !is StoreState.Opening }
    assertIs<StoreState.Ready>(state)
    return store
}

internal fun HabitStore.requireSnapshot(): Snapshot = assertIs<StoreState.Ready>(state.value).snapshot

internal suspend fun HabitStore.addTestHabit(
    name: String,
    kind: HabitKind = HabitKind.CHECK,
    importance: Importance = Importance.MEDIUM,
    weekdays: WeekdayMask = WeekdayMask.EVERY_DAY,
    startDate: LocalDate = LocalDate.of(2026, 3, 2),
): Habit {
    val result = addHabit(
        NewHabit(
            name = name,
            kind = kind,
            weekdays = weekdays,
            startDate = startDate,
            importance = importance,
        ),
    )
    return assertIs<WriteResult.Saved<Habit>>(result).value
}

internal fun MutableClock.setEpochMillis(millis: Long) {
    setInstant(Instant.ofEpochMilli(millis))
}
