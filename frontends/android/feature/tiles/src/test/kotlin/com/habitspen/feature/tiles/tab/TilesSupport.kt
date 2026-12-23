package com.habitspen.feature.tiles.tab

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.NewRoutine
import com.habitspen.core.data.Snapshot
import com.habitspen.core.data.WriteResult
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
import com.habitspen.feature.tiles.Editors
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertIs

internal val DAY: LocalDate = LocalDate.of(2026, 12, 23)

/** Noon of [DAY], where the tests' clock stands. */
internal const val NOON: Int = 12 * 60

/** The tab's ViewModel on the test's store, collecting. The minute never turns over. */
internal fun Editors.tilesModel(saved: SavedStateHandle = SavedStateHandle()): TilesViewModel {
    val model = TilesViewModel(
        store = store,
        clock = clock,
        saved = saved,
        minutes = flowOf(Unit),
        computeOn = UnconfinedTestDispatcher(scope.testScheduler),
    )
    collect(model.state)
    return model
}

internal fun Editors.send(model: TilesViewModel, vararg events: TilesEvent) {
    for (event in events) {
        model.onEvent(event)
        settle()
    }
}

internal suspend fun Editors.habit(
    name: String,
    kind: HabitKind = HabitKind.CHECK,
    routines: List<RoutineId> = emptyList(),
    group: GroupId? = null,
    color: ColorKey = ColorKey.BLUE,
    icon: String = "",
): HabitId {
    val new = NewHabit(
        name = name,
        kind = kind,
        weekdays = WeekdayMask.EVERY_DAY,
        startDate = DAY.minusDays(3),
        routineIds = routines,
        groupId = group,
        color = color,
        icon = IconKey(icon),
        tileSize = TileSize.COMPACT,
    )
    return assertIs<WriteResult.Saved<Habit>>(store.habits.add(new)).value.id
}

internal suspend fun Editors.routine(
    name: String,
    start: LocalTime? = null,
    color: ColorKey = ColorKey.ORANGE,
): RoutineId {
    val new = NewRoutine(name = name, color = color, time = start?.let { RoutineTime(start = it, end = null) })
    return assertIs<WriteResult.Saved<Routine>>(store.routines.add(new, emptySet())).value.id
}

/**
 * A morning and an evening Routine, ungrouped habits, two Groups (one empty) and an archived habit,
 * with a tick and a half-done habit today: what the screenshots show.
 */
internal fun tilesSample(): Snapshot {
    var sample: Snapshot? = null
    runTest {
        editors(this) {
            val morning = routine("Morning", LocalTime.of(7, 0), ColorKey.YELLOW)
            val evening = routine("Evening", LocalTime.of(21, 0), ColorKey.VIOLET)
            val healthId = assertIs<WriteResult.Saved<Group>>(store.groups.add("Health")).value.id
            store.groups.add("Later")
            val run = habit("Morning run", routines = listOf(morning), color = ColorKey.ORANGE, icon = "run")
            habit("Read 20 pages", HabitKind.PERCENT, routines = listOf(evening), icon = "book")
            habit("No phone in bed", HabitKind.AVOID, routines = listOf(evening), color = ColorKey.MAGENTA)
            habit("Water", HabitKind.PERCENT, group = healthId, color = ColorKey.AQUA, icon = "water")
            val stretch = habit("Stretch for ten minutes before bed", routines = listOf(morning), group = healthId)
            val old = habit("Old habit")
            store.habits.archive(old, DAY)
            store.logEntry(run, DAY, 100)
            store.logEntry(stretch, DAY, 50)
            settle()
            sample = snapshot()
        }
    }
    return checkNotNull(sample)
}
