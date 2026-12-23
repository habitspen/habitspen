package com.habitspen.core.data

import com.habitspen.core.database.GroupRow
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.domain.groups.groupNameProblem
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.trimWhiteSpace
import java.time.Clock

/** The writes on Groups (`stage-b.md §9.1`, G16 to G24). */
public class GroupWrites internal constructor(
    private val gate: WriteGate,
    private val clock: Clock,
    private val newId: () -> String,
) {
    /** Makes a Group and moves [habits] into it in one write. */
    public suspend fun add(name: String, habits: Set<HabitId> = emptySet()): WriteResult<Group> = gate.tryTurn {
        val problem = groupProblem(name)
        if (problem != null) {
            return@tryTurn WriteResult.Refused(problem)
        }
        val group = insertGroup(name = name, id = GroupId(newId()), clock = clock)
        moveInto(habitIds = habits, group = group.id)
        WriteResult.Saved(group)
    }.toWriteResult()

    /** Renames a Group, holding its new name to the rules of a new one. */
    public suspend fun rename(id: GroupId, name: String): WriteResult<Group> = gate.tryTurn {
        val live = reads.groups()
        val stored = live.firstOrNull { it.id == id } ?: return@tryTurn WriteResult.Gone
        val problem = groupNameProblem(name = name, groups = live, renaming = id)
        if (problem != null) {
            return@tryTurn WriteResult.Refused(WriteProblem.GroupName(problem))
        }
        val trimmed = name.trimWhiteSpace()
        if (trimmed == stored.name) return@tryTurn WriteResult.Saved(stored)
        val renamed = stored.copy(
            name = trimmed,
            updatedAt = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt),
        )
        groups.put(group = renamed, dirty = true)
        WriteResult.Saved(renamed)
    }.toWriteResult()

    /** Deletes a Group; its habits, archived ones included, stay without one. */
    public suspend fun delete(id: GroupId): WriteResult<Group> = gate.tryTurn {
        val stored = reads.groups().firstOrNull { it.id == id } ?: return@tryTurn WriteResult.Gone
        val stamp = nextStamp(nowMs = clock.millis(), previous = stored.updatedAt)
        groups.put(row = GroupRow.deletion(id = id, updatedAt = stamp), dirty = true)
        for (habit in reads.habits().items) {
            if (habit.groupId != id) continue
            val cleared = habit.copy(
                groupId = null,
                updatedAt = nextStamp(nowMs = clock.millis(), previous = habit.updatedAt),
            )
            habits.put(habit = cleared, dirty = true)
        }
        WriteResult.Saved(stored)
    }.toWriteResult()

    /** Stores [order] as the Groups' order. */
    public suspend fun reorder(order: List<GroupId>): WriteResult<Unit> = gate.tryTurn {
        val stored = reads.groups().associateBy { it.id }
        order.forEachIndexed { position, id ->
            val group = stored[id] ?: return@forEachIndexed
            if (group.position != position) {
                val moved = group.copy(
                    position = position,
                    updatedAt = nextStamp(nowMs = clock.millis(), previous = group.updatedAt),
                )
                groups.put(group = moved, dirty = true)
            }
        }
        WriteResult.Saved(Unit)
    }.toWriteResult()

    /** Puts [habits] in [group], or out of every Group for `null`; one already there isn't touched. */
    public suspend fun move(habits: Set<HabitId>, group: GroupId?): WriteResult<Unit> = gate.tryTurn {
        if (group != null && reads.groups().none { it.id == group }) return@tryTurn WriteResult.Gone
        moveInto(habitIds = habits, group = group)
        WriteResult.Saved(Unit)
    }.toWriteResult()

    private fun WriteTx.moveInto(habitIds: Set<HabitId>, group: GroupId?) {
        if (habitIds.isEmpty()) return
        val live = reads.groups().mapTo(HashSet()) { it.id }
        val moving = reads.habits().items.filter { habit ->
            habit.id in habitIds && habit.groupId?.takeIf { it in live } != group
        }
        for (habit in moving) {
            val stamp = nextStamp(nowMs = clock.millis(), previous = habit.updatedAt)
            habits.put(habit = habit.copy(groupId = group, updatedAt = stamp), dirty = true)
        }
    }
}
