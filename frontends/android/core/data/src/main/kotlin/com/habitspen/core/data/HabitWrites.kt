package com.habitspen.core.data

import com.habitspen.core.database.HabitRow
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.toHabit
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.domain.limits.checkNewGroup
import com.habitspen.core.domain.limits.checkNewHabit
import com.habitspen.core.domain.limits.checkRestoreHabit
import com.habitspen.core.domain.limits.nextPosition
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.domain.scoring.changeWeekdays
import com.habitspen.core.domain.scoring.shortenSchedule
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.trimWhiteSpace
import java.time.Clock
import java.time.LocalDate

/**
 * The writes on habits (`stage-b.md §9.1`), each one transaction behind [WriteGate] that stamps and
 * marks unsent only the rows it really changes, as Flutter's repository does (SH-20, TL-07).
 *
 * Every write works on the row as it is now; a row deleted meanwhile answers [WriteResult.Gone].
 */
public class HabitWrites internal constructor(
    private val gate: WriteGate,
    private val clock: Clock,
    private val newId: () -> String,
) {
    /**
     * Adds a habit at the end of the Habit order, after checking the 512 active and 1,024 total
     * limits. With [newGroup] the Group is made and the habit put in it in the same write.
     */
    public suspend fun add(new: NewHabit, newGroup: String? = null): WriteResult<Habit> = gate.tryTurn {
        val existing = reads.habits().items
        val problem = newGroup?.let { groupProblem(it) }
            ?: checkNewHabit(activeHabits = existing.count { !it.isArchived }, liveHabits = existing.size)
        if (problem != null) {
            return@tryTurn WriteResult.Refused(problem)
        }
        val group = newGroup?.let { insertGroup(name = it, id = GroupId(newId()), clock = clock) }
        val habit = Habit(
            id = HabitId(newId()),
            name = new.name.trimWhiteSpace(),
            kind = new.kind,
            startDate = new.startDate,
            schedule = listOf(ScheduleSegment(start = new.startDate, weekdays = new.weekdays)),
            routineIds = liveRoutineIds(new.routineIds),
            groupId = group?.id ?: liveGroupIdOrNull(new.groupId),
            description = new.description.trimWhiteSpace(),
            importance = new.importance,
            reminderTime = new.reminderTime,
            color = new.color,
            icon = new.icon,
            tileSize = new.tileSize,
            position = nextPosition(existing.map { it.position }),
            archivedOn = null,
            updatedAt = nextStamp(nowMs = clock.millis(), previous = null),
        )
        habits.put(habit = habit, dirty = true)
        WriteResult.Saved(habit)
    }.toWriteResult()

    /**
     * Saves what the person changed. A change of weekdays applies from [today], so no earlier day
     * moves (K7); when the server's 60 schedule parts leave no way to keep the past, nothing is
     * saved and the answer names the habit. With [newGroup] the Group is made in the same write.
     */
    public suspend fun save(
        id: HabitId,
        edit: HabitEdit,
        today: LocalDate,
        newGroup: String? = null,
    ): WriteResult<Habit> = gate.tryTurn {
        val stored = liveHabit(id) ?: return@tryTurn WriteResult.Gone
        val schedule = edit.weekdays?.let { scheduleFrom(stored, it, today) ?: return@tryTurn cantChange(stored) }
        val problem = newGroup?.let { groupProblem(it) }
        if (problem != null) {
            return@tryTurn WriteResult.Refused(problem)
        }
        val group = newGroup?.let { insertGroup(name = it, id = GroupId(newId()), clock = clock) }
        val edited = patched(stored, edit, schedule).let { if (group == null) it else it.copy(groupId = group.id) }
        WriteResult.Saved(putIfChanged(stored = stored, edited = edited))
    }.toWriteResult()

    /** Hides the habit from Today from [today] on; its history stays. */
    public suspend fun archive(id: HabitId, today: LocalDate): WriteResult<Habit> = gate.tryTurn {
        val stored = liveHabit(id) ?: return@tryTurn WriteResult.Gone
        if (stored.isArchived) return@tryTurn WriteResult.Saved(stored)
        WriteResult.Saved(putIfChanged(stored = stored, edited = stored.copy(archivedOn = today)))
    }.toWriteResult()

    /** Brings an archived habit back, unless 512 habits are active already. */
    public suspend fun restore(id: HabitId): WriteResult<Habit> = gate.tryTurn {
        val stored = liveHabit(id) ?: return@tryTurn WriteResult.Gone
        if (!stored.isArchived) return@tryTurn WriteResult.Saved(stored)
        val refusal: LimitRefusal? = checkRestoreHabit(activeHabits = reads.habits().items.count { !it.isArchived })
        if (refusal != null) {
            return@tryTurn WriteResult.Refused(refusal)
        }
        WriteResult.Saved(putIfChanged(stored = stored, edited = stored.copy(archivedOn = null)))
    }.toWriteResult()

    /**
     * Deletes the habit with its whole log and takes its link off journal entries, which stay.
     * Returns the habit as it was.
     */
    public suspend fun delete(id: HabitId): WriteResult<Habit> = gate.tryTurn {
        val stored = liveHabit(id) ?: return@tryTurn WriteResult.Gone
        val stamp = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt)
        val marker = HabitRow.deletion(id = id, kind = stored.kind, startDate = stored.startDate, updatedAt = stamp)
        habits.put(row = marker, dirty = true)
        entries.deleteLog(id)
        for (row in journalEntries.linkedTo(id)) {
            val unlinked = row.copy(
                habitId = null,
                updatedAt = nextStamp(nowMs = clock.millis(), previous = row.updatedAt),
            )
            journalEntries.put(row = unlinked, dirty = true)
        }
        WriteResult.Saved(stored)
    }.toWriteResult()

    /** Sets the Tile's width on Today. */
    public suspend fun setTileSize(id: HabitId, size: TileSize): WriteResult<Habit> = gate.tryTurn {
        val stored = liveHabit(id) ?: return@tryTurn WriteResult.Gone
        WriteResult.Saved(putIfChanged(stored = stored, edited = stored.copy(tileSize = size)))
    }.toWriteResult()

    /**
     * Stores [order] as the Habit order (G23, TL-03). A habit named in [groupOf] also moves to that
     * Group, or out of every Group for `null`; the others keep theirs.
     */
    public suspend fun arrange(order: List<HabitId>, groupOf: Map<HabitId, GroupId?>): WriteResult<Unit> =
        gate.tryTurn {
            val stored = reads.habits().items.associateBy { it.id }
            order.forEachIndexed { position, id ->
                val habit = stored[id] ?: return@forEachIndexed
                val group = if (id in groupOf) liveGroupIdOrNull(groupOf[id]) else habit.groupId
                putIfChanged(stored = habit, edited = habit.copy(position = position, groupId = group))
            }
            WriteResult.Saved(Unit)
        }.toWriteResult()

    private fun WriteTx.putIfChanged(stored: Habit, edited: Habit): Habit {
        if (edited == stored) return stored
        val stamped = edited.copy(updatedAt = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt))
        habits.put(habit = stamped, dirty = true)
        return stamped
    }

    private fun WriteTx.patched(stored: Habit, edit: HabitEdit, schedule: List<ScheduleSegment>?): Habit = stored.copy(
        name = edit.name?.trimWhiteSpace() ?: stored.name,
        description = edit.description?.trimWhiteSpace() ?: stored.description,
        importance = edit.importance ?: stored.importance,
        schedule = schedule ?: stored.schedule,
        reminderTime = if (edit.reminderTime == null) stored.reminderTime else edit.reminderTime.to,
        color = edit.color ?: stored.color,
        icon = edit.icon ?: stored.icon,
        routineIds = edit.routineIds?.let { liveRoutineIds(it) } ?: stored.routineIds,
        groupId = if (edit.groupId == null) stored.groupId else liveGroupIdOrNull(edit.groupId.to),
    )

    private fun scheduleFrom(stored: Habit, weekdays: WeekdayMask, today: LocalDate): List<ScheduleSegment>? =
        shortenSchedule(
            schedule = changeWeekdays(schedule = stored.schedule, weekdays = weekdays, effectiveFrom = today),
            startDate = stored.startDate,
        )

    private fun cantChange(habit: Habit): WriteResult<Nothing> =
        WriteResult.Refused(WriteProblem.DaysCantChange(habit.name))
}

private fun WriteTx.liveHabit(id: HabitId): Habit? = habits.findRow(id)?.toHabit()

private fun WriteTx.liveRoutineIds(ids: List<RoutineId>): List<RoutineId> {
    if (ids.isEmpty()) return emptyList()
    val live = reads.routines().mapTo(HashSet()) { it.id }
    return ids.distinct().filter { it in live }
}

private fun WriteTx.liveGroupIdOrNull(id: GroupId?): GroupId? =
    id?.takeIf { wanted -> reads.groups().any { it.id == wanted } }

/** Why a Group called [name] can't be made: its name, then the 128 live and 384 stored limits. */
internal fun WriteTx.groupProblem(name: String): WriteProblem? =
    checkNewGroup(name = name, liveGroups = reads.groups(), storedGroupRows = reads.storedGroupRows())

/** Makes a Group at the end of the Groups' order; [groupProblem] must have answered `null`. */
internal fun WriteTx.insertGroup(name: String, id: GroupId, clock: Clock): Group {
    val group = Group(
        id = id,
        name = name.trimWhiteSpace(),
        position = nextPosition(reads.groups().map { it.position }),
        updatedAt = nextStamp(nowMs = clock.millis(), previous = null),
    )
    groups.put(group = group, dirty = true)
    return group
}
