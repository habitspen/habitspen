package com.habitspen.core.data

import com.habitspen.core.database.HabitsDb
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Importance
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitsDb
import com.habitspen.core.testing.noServer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertIs

internal const val DEFAULT_TEST_BUDGET_BYTES: Long = 16L * 1024L * 1024L

internal fun testClock(day: LocalDate = LocalDate.of(2026, 6, 30)): MutableClock =
    MutableClock(date = day, zone = ZoneOffset.UTC)

// A folder of its own for every store; nothing is made until a file is staged.
internal fun testBackupFiles(
    io: CoroutineDispatcher,
    folder: File = File(System.getProperty("java.io.tmpdir"), "habitspen-import-${java.util.UUID.randomUUID()}"),
    freeBytes: () -> Long = { Long.MAX_VALUE },
): BackupFiles = BackupFiles(folder = folder, freeBytes = freeBytes, io = io)

internal suspend fun openStore(
    db: HabitsDb,
    writer: CoroutineDispatcher,
    clock: MutableClock = testClock(),
    budgetBytes: Long = DEFAULT_TEST_BUDGET_BYTES,
    figuresHooks: FiguresHooks = FiguresHooks(),
    stepHooks: StoreStepHooks = StoreStepHooks(),
    backupFiles: BackupFiles = testBackupFiles(writer),
    backupHooks: BackupHooks = BackupHooks(),
    server: ServerAccess = noServer(writer),
    idGenerator: () -> String = { java.util.UUID.randomUUID().toString() },
): HabitStore {
    val store = HabitStore(
        db = db,
        clock = clock,
        writer = writer,
        figureBudgetBytes = budgetBytes,
        backupFiles = backupFiles,
        server = server,
        inside = StoreInside(
            idGenerator = idGenerator,
            hooks = StoreHooks(figures = figuresHooks, steps = stepHooks, backup = backupHooks),
        ),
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
    val result = habits.add(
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

/** A store over a real temporary file, closed with its database when [block] ends. */
internal suspend fun withStore(
    dispatcher: CoroutineDispatcher,
    clock: MutableClock = testClock(),
    block: suspend (store: HabitStore, temp: TempHabitsDb) -> Unit,
) {
    TempHabitsDb.create(io = dispatcher).use { temp ->
        val store = openStore(db = temp.db, writer = dispatcher, clock = clock)
        try {
            block(store, temp)
        } finally {
            store.close()
        }
    }
}

internal fun <T> WriteResult<T>.saved(): T = assertIs<WriteResult.Saved<T>>(this).value

internal fun <T> WriteResult<T>.refusedWith(): WriteProblem = assertIs<WriteResult.Refused>(this).problem

/** The rows the patched snapshot holds must be the rows a freshly opened store reads from the file. */
internal suspend fun assertSameAsReopened(
    temp: TempHabitsDb,
    dispatcher: CoroutineDispatcher,
    clock: MutableClock,
    patched: HabitStore,
) {
    val db = HabitsDb(file = temp.file, io = dispatcher, freeBytes = { Long.MAX_VALUE })
    val fresh = openStore(db = db, writer = dispatcher, clock = clock)
    try {
        val expected = fresh.requireSnapshot()
        val actual = patched.requireSnapshot()
        assertEquals(expected.habits, actual.habits)
        assertEquals(expected.routines, actual.routines)
        assertEquals(expected.groups, actual.groups)
        assertEquals(expected.notedDays, actual.notedDays)
        val today = LocalDate.now(clock)
        assertEquals(expected.dayView(today), actual.dayView(today))
        assertEquals(expected.habitStats(today), actual.habitStats(today))
    } finally {
        fresh.close()
        db.close()
    }
}

/** What a write turn on the test's database gave back. */
internal fun <T> com.habitspen.core.database.GateResult<T>.okValue(): T =
    assertIs<com.habitspen.core.database.GateResult.Ok<T>>(this).value
