package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.WeekdayMask
import java.time.LocalTime

internal enum class TilesSegment { HABITS, ROUTINES }

internal enum class TilesMode { BROWSE, GROUPING, REORDERING }

/** What a habit looks like wherever it is named. */
@Immutable
internal data class HabitLook(
    val id: HabitId,
    val name: String,
    val kind: HabitKind,
    val color: ColorKey,
    val icon: IconKey,
)

@Immutable
internal data class HabitRowState(
    val look: HabitLook,
    val days: WeekdayMask,
    val routineNames: List<String>,
    val reminder: LocalTime?,
    val importance: Importance,
)

/** The ungrouped habits ([group] null), or one Group's habits under its heading. */
@Immutable
internal data class GroupPart(val group: Group?, val folded: Boolean, val rows: List<HabitRowState>)

@Immutable
internal data class RoutineRowState(
    val id: RoutineId,
    val name: String,
    val icon: IconKey,
    val color: ColorKey,
    val time: RoutineTime?,
    val days: WeekdayMask,
    val habitCount: Int,
    val doneToday: Boolean,
)

/** One row of Reorder mode: a Group's heading or a habit. */
internal fun habitKey(habit: HabitId): String = "habit-${habit.value}"

internal fun groupKey(group: GroupId): String = "group-${group.value}"

internal sealed interface ReorderRow {
    val key: String

    @Immutable
    data class Heading(val group: Group, val canUp: Boolean, val canDown: Boolean) : ReorderRow {
        override val key: String get() = groupKey(group.id)
    }

    @Immutable
    data class Item(val look: HabitLook, val groupId: GroupId?, val canUp: Boolean, val canDown: Boolean) : ReorderRow {
        override val key: String get() = habitKey(look.id)
    }
}

internal sealed interface StopStatus {
    data object Done : StopStatus

    data object Later : StopStatus

    data class Left(val count: Int) : StopStatus

    data class StartsIn(val minutes: Int) : StopStatus
}

@Immutable
internal data class TimelineChip(val look: HabitLook, val done: Boolean)

/** One Routine on today's timeline, with its habits to tick. */
@Immutable
internal data class TimelineStop(
    val id: RoutineId,
    val name: String,
    val color: ColorKey,
    val time: LocalTime?,
    val featured: Boolean,
    val done: Boolean,
    val status: StopStatus,
    val chips: List<TimelineChip>,
)

/** What is open over the tab. */
internal sealed interface TilesSheet {
    @Immutable
    data class MoveTo(val count: Int, val groups: List<Group>) : TilesSheet

    @Immutable
    data class NewGroup(val groups: List<Group>) : TilesSheet

    @Immutable
    data class EditGroup(val group: Group, val habitCount: Int, val groups: List<Group>, val confirmDelete: Boolean) :
        TilesSheet
}

/** A short message to show once. */
internal sealed interface TilesNotice {
    data class Moved(val count: Int, val group: String?) : TilesNotice

    data class Restored(val name: String) : TilesNotice

    data class GroupDeleted(val name: String) : TilesNotice

    /** A tick was taken back together with its note; Undo brings both back. */
    data class Cleared(val name: String) : TilesNotice

    data class Refused(val problem: WriteProblem) : TilesNotice

    data class Failed(val storageFull: Boolean) : TilesNotice
}

internal data class Noticed(val id: Int, val notice: TilesNotice)

@Immutable
internal data class TilesUiState(
    val ready: Boolean = false,
    val segment: TilesSegment = TilesSegment.HABITS,
    val mode: TilesMode = TilesMode.BROWSE,
    val activeCount: Int = 0,
    val groupCount: Int = 0,
    val parts: List<GroupPart> = emptyList(),
    val reorder: List<ReorderRow> = emptyList(),
    val selected: Set<HabitId> = emptySet(),
    val archived: List<HabitLook> = emptyList(),
    val archivedOpen: Boolean = false,
    val routines: List<RoutineRowState> = emptyList(),
    val timeline: List<TimelineStop> = emptyList(),
    val sheet: TilesSheet? = null,
    val notice: Noticed? = null,
) {
    /** Reorder has something to move. */
    val canReorder: Boolean get() = activeCount >= 2 || groupCount >= 2
}

internal sealed interface TilesEvent {
    /** The tab came into view. The wait for the next minute stands still while the phone sleeps. */
    data object CameIntoView : TilesEvent

    data class Show(val segment: TilesSegment) : TilesEvent

    data object ToggleGrouping : TilesEvent

    data object ToggleReorder : TilesEvent

    /** Another tab came up: Group mode and Reorder end. */
    data object LeaveModes : TilesEvent

    data class Select(val habit: HabitId) : TilesEvent

    data class Fold(val group: GroupId) : TilesEvent

    data object ToggleArchived : TilesEvent

    data class Restore(val habit: HabitId) : TilesEvent

    data object AskMove : TilesEvent

    data object AskNewGroup : TilesEvent

    /** Moves the selected habits into [group], or out of every Group for null. */
    data class MoveTo(val group: GroupId?) : TilesEvent

    /** Makes a Group of the selected habits. */
    data class CreateGroup(val name: String) : TilesEvent

    data class EditGroup(val group: GroupId) : TilesEvent

    data class RenameGroup(val name: String) : TilesEvent

    data object AskDeleteGroup : TilesEvent

    data object KeepGroup : TilesEvent

    data object DeleteGroup : TilesEvent

    data object CloseSheet : TilesEvent

    /** The row of Reorder mode named [key] was dropped as the row number [to]. */
    data class DropRow(val key: String, val to: Int) : TilesEvent

    data class StepHabit(val habit: HabitId, val by: Int) : TilesEvent

    data class StepGroup(val group: GroupId, val by: Int) : TilesEvent

    data class Tick(val habit: HabitId) : TilesEvent

    data object UndoClear : TilesEvent

    data class NoticeShown(val id: Int) : TilesEvent
}
