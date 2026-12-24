package com.habitspen.feature.today

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.ui.tile.HabitTileState
import com.habitspen.core.ui.week.WeekDayState
import java.time.LocalDate
import java.time.YearMonth

/** The day's score, its streak of perfect days, and what the ring shows. */
@Immutable
internal data class DayScore(
    /** The score, or null when no habit counts. */
    val score: Double? = null,
    val perfect: Boolean = false,
    /** Perfect days in a row up to the shown day. */
    val streak: Int = 0,
    /** Counts the times the day reached 100% while the app was open; a new number starts the burst. */
    val celebration: Int = 0,
)

/** The weeks and months that can be reached, and the days already worked out. */
@Immutable
internal data class TodayWeeks(
    /** The Monday of the week in the strip. */
    val shown: LocalDate,
    val first: LocalDate,
    val last: LocalDate,
    /** The shown week and its neighbours, by their Monday. */
    val days: Map<LocalDate, List<WeekDayState>>,
    val earliestMonth: YearMonth,
)

/** A Tile with the Group it belongs to. */
@Immutable
internal data class TodayTile(val tile: HabitTileState, val group: GroupId?) {
    val id: HabitId get() = tile.id
}

/** A Group's heading on Today. */
@Immutable
internal data class TodayGroup(val id: GroupId, val name: String, val folded: Boolean)

/** The Tiles of the day in the person's own order; the grid puts them into its parts. */
@Immutable
internal data class TodayTiles(
    val tiles: List<TodayTile> = emptyList(),
    val groups: List<TodayGroup> = emptyList(),
    val completedFolded: Boolean = false,
)

/** What a Routine card says about its habits. */
@Immutable
internal sealed interface RoutineStatus {
    data object NoHabits : RoutineStatus

    data object Later : RoutineStatus

    data object Done : RoutineStatus

    data class Left(val count: Int) : RoutineStatus

    data class StartsIn(val minutes: Int) : RoutineStatus
}

/** A habit in an open Routine card. */
@Immutable
internal data class RoutineRow(
    val id: HabitId,
    val name: String,
    val kind: HabitKind,
    val icon: IconKey,
    val color: ColorKey,
    val done: Boolean,
)

/** A Routine's card on Today. */
@Immutable
internal data class RoutineCard(
    val id: RoutineId,
    val name: String,
    val icon: IconKey,
    val color: ColorKey,
    val time: RoutineTime?,
    val status: RoutineStatus,
    /** It is under way, or the next one. */
    val featured: Boolean,
    val finished: Int,
    /** The habits due that day. */
    val rows: List<RoutineRow>,
) {
    val total: Int get() = rows.size
    val allDone: Boolean get() = status == RoutineStatus.Done
}

/** The Routine cards in the order of the day. */
@Immutable
internal data class TodayRoutines(
    val cards: List<RoutineCard> = emptyList(),
    /** The one whose time it is; null on any other day. */
    val current: Int? = null,
) {
    /** Where the carousel opens. */
    val first: Int get() = current ?: cards.indexOfFirst { it.featured }.coerceAtLeast(0)
}

/** Why there is no Tile. */
internal enum class TodayEmpty { NOTHING_SCHEDULED, NO_HABITS }

/** What Today is being used for. */
internal enum class TodayMode { BROWSE, MENU, EDITING }

/** Something to say in a toast. */
@Immutable
internal sealed interface TodayNotice {
    /** A tick was taken back together with its note. */
    data class Cleared(val name: String) : TodayNotice

    /** Everything due today is done. */
    data class Celebrated(val streak: Int) : TodayNotice

    data class Refused(val problem: WriteProblem) : TodayNotice

    data class Failed(val storageFull: Boolean) : TodayNotice
}

/** A [notice] with its number, so the same words can be said twice. */
@Immutable
internal data class Noticed(val id: Int, val notice: TodayNotice)

/** Everything Today shows. */
@Immutable
internal data class TodayUiState(
    val day: LocalDate,
    val today: LocalDate,
    val score: DayScore,
    val weeks: TodayWeeks,
    val routines: TodayRoutines = TodayRoutines(),
    val grid: TodayTiles = TodayTiles(),
    val empty: TodayEmpty? = null,
    /** The one habit still missing for 100% today, or null. */
    val lastLeft: HabitId? = null,
    val mode: TodayMode = TodayMode.BROWSE,
    val notice: Noticed? = null,
    /** Journal entries of the day shown, for the count on **Write about today**. */
    val entries: Int = 0,
) {
    val isToday: Boolean get() = day == today
    val isFuture: Boolean get() = day.isAfter(today)
}

/** What can happen on Today. */
internal sealed interface TodayEvent {
    /** The tab came into view. The wait for the next minute stands still while the phone sleeps. */
    data object CameIntoView : TodayEvent

    data class PickDay(val day: LocalDate) : TodayEvent

    data class ShowWeek(val monday: LocalDate) : TodayEvent

    data object BackToToday : TodayEvent

    /** The circle of a habit, or its row in a Routine card; [celebrate] when 100% may be celebrated. */
    data class Tick(val habit: HabitId, val celebrate: Boolean) : TodayEvent

    /** A percentage, or a half of the Clean and Slip switch. */
    data class SetValue(val habit: HabitId, val value: Int, val celebrate: Boolean) : TodayEvent

    data object UndoClear : TodayEvent

    data object FoldCompleted : TodayEvent

    data class FoldGroup(val group: GroupId) : TodayEvent

    data object EnterEditLayout : TodayEvent

    data object OpenMenu : TodayEvent

    /** Closes the create menu or ends Edit layout. */
    data object LeaveModes : TodayEvent

    /** The Tiles of the day in a new order. */
    data class Arrange(val order: List<HabitId>) : TodayEvent

    /** Moves a Tile one place among its neighbours, [by] −1 or 1, for TalkBack. */
    data class Step(val habit: HabitId, val by: Int) : TodayEvent

    data class Resize(val habit: HabitId) : TodayEvent

    data class NoticeShown(val id: Int) : TodayEvent
}
