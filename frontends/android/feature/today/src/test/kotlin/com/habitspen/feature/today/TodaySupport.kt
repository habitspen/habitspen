package com.habitspen.feature.today

import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.NewRoutine
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.ui.tile.HabitTileState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertIs

/** A Wednesday; the tests' clock stands at its noon. */
internal val DAY: LocalDate = LocalDate.of(2026, 12, 23)

/** A guest's store on a temporary database, with Today's ViewModel on it. */
internal class TodayBench(private val scope: TestScope, val store: HabitStore, val clock: MutableClock) {

    private val minutes = MutableStateFlow(0)

    /** Today, collecting. A minute passes only when a test says so. */
    val model: TodayViewModel by lazy {
        TodayViewModel(
            store = store,
            clock = clock,
            minutes = minutes.map { },
            computeOn = UnconfinedTestDispatcher(scope.testScheduler),
        ).also {
            it.state.launchIn(scope.backgroundScope)
            settle()
        }
    }

    val state: TodayUiState get() = model.state.value

    fun settle() {
        scope.advanceUntilIdle()
    }

    fun minutePasses() {
        minutes.value += 1
        settle()
    }

    fun send(vararg events: TodayEvent) {
        for (event in events) {
            model.onEvent(event)
            settle()
        }
    }

    fun tick(habit: HabitId, celebrate: Boolean = true) {
        send(TodayEvent.Tick(habit = habit, celebrate = celebrate))
    }

    fun tile(habit: HabitId): HabitTileState = state.grid.tiles.single { it.id == habit }.tile

    fun snapshot(): Snapshot = assertIs<StoreState.Ready>(store.state.value).snapshot

    fun valueOn(habit: HabitId, day: LocalDate): Int? =
        snapshot().dayView(day).items.single { it.habit.id == habit }.value

    /** The names of the active habits in the person's own order. */
    fun order(): List<String> = snapshot().habits.filter { !it.isArchived }.map { it.name }

    suspend fun habit(
        name: String,
        kind: HabitKind = HabitKind.CHECK,
        start: LocalDate = DAY.minusDays(3),
        days: WeekdayMask = WeekdayMask.EVERY_DAY,
        look: HabitLook = HabitLook(),
    ): HabitId {
        val new = NewHabit(
            name = name,
            kind = kind,
            weekdays = days,
            startDate = start,
            routineIds = look.routines,
            groupId = look.group,
            color = look.color,
            icon = IconKey(look.icon),
            tileSize = look.size,
        )
        return assertIs<WriteResult.Saved<Habit>>(store.habits.add(new)).value.id
    }

    suspend fun group(name: String): GroupId = assertIs<WriteResult.Saved<Group>>(store.groups.add(name)).value.id

    suspend fun routine(
        name: String,
        start: LocalTime? = null,
        end: LocalTime? = null,
        color: ColorKey = ColorKey.ORANGE,
    ): RoutineId {
        val new = NewRoutine(name = name, color = color, time = start?.let { RoutineTime(start = it, end = end) })
        return assertIs<WriteResult.Saved<Routine>>(store.routines.add(new, emptySet())).value.id
    }
}

internal class HabitLook(
    val routines: List<RoutineId> = emptyList(),
    val group: GroupId? = null,
    val color: ColorKey = ColorKey.BLUE,
    val icon: String = "",
    val size: TileSize = TileSize.COMPACT,
)

/**
 * Runs [body] with a fresh guest at [time] on [DAY]. The test class sets the Main dispatcher. With
 * [slowWrites] a write waits for `settle`, as it does on a slow phone.
 */
internal fun today(
    time: LocalTime = LocalTime.NOON,
    slowWrites: Boolean = false,
    body: suspend TodayBench.() -> Unit,
) {
    runTest {
        val clock = MutableClock(date = DAY, time = time)
        val writer = if (slowWrites) StandardTestDispatcher(testScheduler) else UnconfinedTestDispatcher(testScheduler)
        TempHabitStore.create(clock = clock, dispatcher = writer).use { temp ->
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            temp.store.startGuest()
            TodayBench(scope = this, store = temp.store, clock = clock).body()
        }
    }
}

/** A Tile without a database behind it. */
internal fun tileOf(
    name: String,
    value: Int? = null,
    group: String? = null,
    kind: HabitKind = HabitKind.CHECK,
    wide: Boolean = false,
): TodayTile = TodayTile(
    tile = HabitTileState(
        id = HabitId(name),
        name = name,
        kind = kind,
        color = ColorKey.BLUE,
        icon = IconKey(""),
        wide = wide,
        value = value,
        streak = TileStreak(count = 0, lit = false),
        streakBefore = 0,
    ),
    group = group?.let { GroupId(it) },
)

/**
 * A morning, a midday and an evening Routine, ungrouped habits of every kind, a Group, one habit
 * done and one half done: what the screenshots show.
 */
internal fun todaySample(day: LocalDate = DAY, monday: LocalDate = mondayOf(day)): TodayUiState {
    var sample: TodayUiState? = null
    today {
        val morning = routine(
            name = "Morning",
            start = LocalTime.of(7, 0),
            end = LocalTime.of(8, 30),
            color = ColorKey.YELLOW,
        )
        val midday = routine("Midday reset", LocalTime.of(12, 30), color = ColorKey.AQUA)
        routine("Evening", LocalTime.of(21, 0), color = ColorKey.VIOLET)
        val health = group("Health")
        val run = habit(
            name = "Morning run",
            look = HabitLook(listOf(morning), color = ColorKey.ORANGE, icon = "run", size = TileSize.WIDE),
        )
        val read = habit("Read 20 pages", HabitKind.PERCENT, look = HabitLook(listOf(midday), icon = "book"))
        habit("No phone in bed", HabitKind.AVOID, look = HabitLook(color = ColorKey.MAGENTA))
        habit("Drink water", look = HabitLook(listOf(midday), health, ColorKey.AQUA, "water"))
        val sugar = habit("No sugar", HabitKind.AVOID, look = HabitLook(group = health, color = ColorKey.GREEN))
        for (back in 1L..2L) {
            store.logEntry(run, DAY.minusDays(back), 100)
            store.logEntry(read, DAY.minusDays(back), 100)
        }
        store.logEntry(run, DAY, 100)
        store.logEntry(read, DAY, 45)
        store.logEntry(sugar, DAY, 0)
        settle()
        sample = todayContent(
            snapshot = snapshot(),
            now = DAY.atTime(LocalTime.NOON),
            day = day,
            monday = monday,
        )
    }
    return checkNotNull(sample)
}

/** A habit's row in a Routine card. */
internal fun routineRow(name: String, done: Boolean = false): RoutineRow = RoutineRow(
    id = HabitId(name),
    name = name,
    kind = HabitKind.CHECK,
    icon = IconKey(""),
    color = ColorKey.BLUE,
    done = done,
)
