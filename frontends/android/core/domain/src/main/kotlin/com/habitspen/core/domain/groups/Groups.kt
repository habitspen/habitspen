package com.habitspen.core.domain.groups

import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.codePointLength
import com.habitspen.core.model.compareCodePoints
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.trimWhiteSpace

private const val UNGROUPED_PART_KEY = "ungrouped"

/** Maximum Group name length typed locally, in Unicode code points (`schemas.py` `GroupName`, 03b §4). */
public const val MAX_GROUP_NAME: Int = 40

/** Maximum Group name length accepted from sync, in Unicode code points (`schemas.py` `SyncGroupName`, 03b §4). */
public const val MAX_SYNC_GROUP_NAME: Int = 60

/** Reserved Group name disallowed so it never clashes with Today's Completed section (G16, 03b §4). */
public const val RESERVED_GROUP_NAME: String = "Completed"

/**
 * Why a proposed Group name cannot be saved (G16, 03b §4).
 */
public sealed interface GroupNameProblem {
    /** The trimmed name is empty. */
    public data object Missing : GroupNameProblem

    /** The trimmed name exceeds [MAX_GROUP_NAME] Unicode code points. */
    public data object TooLong : GroupNameProblem

    /** The trimmed name matches [RESERVED_GROUP_NAME] ignoring capitals. */
    public data object Reserved : GroupNameProblem

    /** Another live Group already uses the same trimmed name ignoring capitals. */
    public data class Taken(
        /** The existing Group whose name clashed. */
        val existing: Group,
    ) : GroupNameProblem
}

/**
 * Validates a proposed Group [name] against live [groups], returning the first [GroupNameProblem]
 * found or `null` when valid (G16, 03b §4).
 *
 * When [renaming] is set, that Group's own name (even in different capitals) is allowed.
 */
public fun groupNameProblem(name: String, groups: List<Group>, renaming: GroupId? = null): GroupNameProblem? {
    val trimmed = name.trimWhiteSpace()
    if (trimmed.isEmpty()) return GroupNameProblem.Missing
    if (trimmed.codePointLength() > MAX_GROUP_NAME) return GroupNameProblem.TooLong
    val folded = trimmed.foldCase()
    if (folded == RESERVED_GROUP_NAME.foldCase()) return GroupNameProblem.Reserved
    val clash = groups.firstOrNull { group ->
        group.id != renaming && group.name.trimWhiteSpace().foldCase() == folded
    }
    return clash?.let { GroupNameProblem.Taken(it) }
}

/**
 * Returns [habit]'s Group ID if it is present in [liveIds], otherwise `null` (03b §4).
 */
public fun liveGroupId(habit: Habit, liveIds: Set<GroupId>): GroupId? {
    val id = habit.groupId ?: return null
    return if (id in liveIds) id else null
}

/**
 * One section of a habit list: ungrouped items ([group] == `null`) or one Group's items (03b §4).
 */
public data class HabitPart<T>(
    /** Live Group for this part, or `null` for the ungrouped part. */
    val group: Group?,
    /** Items belonging to this part, in their original relative order. */
    val items: List<T>,
) {
    /** Stable key for this part: `"ungrouped"` or the Group's ID string. */
    public val key: String
        get() = group?.id?.value ?: UNGROUPED_PART_KEY
}

/**
 * Splits [items] into parts (G19, 03b §4): ungrouped items first when non-empty (no heading), then
 * each Group in [groups] in its given order with its matching items in their relative order.
 *
 * Items referencing a Group ID not in [groups] are placed in the ungrouped part. Tiles passes
 * [keepEmptyGroups] = `true` (G15); Today passes `false`.
 */
public fun <T> habitParts(
    items: List<T>,
    groups: List<Group>,
    keepEmptyGroups: Boolean = true,
    groupOf: (T) -> GroupId?,
): List<HabitPart<T>> {
    val ungrouped = ArrayList<T>()
    val byGroup = LinkedHashMap<GroupId, MutableList<T>>(groups.size)
    for (group in groups) {
        byGroup[group.id] = ArrayList()
    }
    for (item in items) {
        val target = groupOf(item)?.let { byGroup[it] }
        if (target != null) {
            target.add(item)
        } else {
            ungrouped.add(item)
        }
    }
    return buildList {
        if (ungrouped.isNotEmpty()) {
            add(HabitPart(group = null, items = ungrouped.toList()))
        }
        for (group in groups) {
            val grouped = byGroup[group.id].orEmpty()
            if (keepEmptyGroups || grouped.isNotEmpty()) {
                add(HabitPart(group = group, items = grouped.toList()))
            }
        }
    }
}

/**
 * Stably sorts [items] by part (ungrouped first, then each Group in [groups] order), keeping their
 * relative order within each part (G24, T-11, 03b §4).
 */
public fun <T> inParts(items: List<T>, groups: List<Group>, groupOf: (T) -> GroupId?): List<T> =
    habitParts(items = items, groups = groups, keepEmptyGroups = false, groupOf = groupOf)
        .flatMap { it.items }

/**
 * One row shown in Tiles Reorder mode (G23, TL-03, 03b §4).
 */
public sealed interface ReorderLine {
    /** A habit row. */
    public data class HabitLine(
        /** Habit represented by this row. */
        val habit: Habit,
    ) : ReorderLine

    /** A Group heading row. */
    public data class Heading(
        /** Group represented by this heading row. */
        val group: Group,
    ) : ReorderLine
}

/**
 * What a completed drag move in Tiles Reorder mode persists (G23, TL-03, 03b §4).
 */
public sealed interface ReorderResult {
    /** A Group heading was moved, producing a new Group order (its habits travel with it). */
    public data class Groups(
        /** New Group ID order from top to bottom. */
        val order: List<GroupId>,
    ) : ReorderResult

    /** A habit row was moved, producing a new habit order and each habit's resulting Group. */
    public data class Habits(
        /** New habit ID order from top to bottom. */
        val order: List<HabitId>,
        /** Resulting Group ID (or `null` for ungrouped) for every habit in [order]. */
        val groupOf: Map<HabitId, GroupId?>,
    ) : ReorderResult
}

/**
 * Flattens [habits] and [groups] into Tiles Reorder rows: each part's heading (for a Group)
 * followed by its habits (G23, 03b §4).
 */
public fun reorderLines(habits: List<Habit>, groups: List<Group>): List<ReorderLine> =
    habitParts(items = habits, groups = groups, keepEmptyGroups = true) { it.groupId }
        .flatMap { part ->
            buildList {
                if (part.group != null) add(ReorderLine.Heading(part.group))
                for (habit in part.items) {
                    add(ReorderLine.HabitLine(habit))
                }
            }
        }

/**
 * Computes the [ReorderResult] after moving row [from] to index [to] in [lines], or `null` when
 * either index is out of bounds, [from] == [to], or a moved heading leaves Group order unchanged
 * (G23, 03b §4).
 */
public fun reorderResult(lines: List<ReorderLine>, from: Int, to: Int): ReorderResult? {
    if (from !in lines.indices || to !in lines.indices || from == to) return null
    val moved = lines[from]
    val reordered = lines.toMutableList()
    reordered.removeAt(from)
    reordered.add(to, moved)

    return when (moved) {
        is ReorderLine.Heading -> {
            val previousOrder = lines.filterIsInstance<ReorderLine.Heading>().map { it.group.id }
            val nextOrder = reordered.filterIsInstance<ReorderLine.Heading>().map { it.group.id }
            if (nextOrder == previousOrder) null else ReorderResult.Groups(nextOrder)
        }

        is ReorderLine.HabitLine -> {
            var currentGroup: GroupId? = null
            val order = ArrayList<HabitId>(reordered.size)
            val groupOf = LinkedHashMap<HabitId, GroupId?>(reordered.size)
            for (line in reordered) {
                when (line) {
                    is ReorderLine.Heading -> currentGroup = line.group.id

                    is ReorderLine.HabitLine -> {
                        order.add(line.habit.id)
                        groupOf[line.habit.id] = currentGroup
                    }
                }
            }
            ReorderResult.Habits(order = order.toList(), groupOf = groupOf.toMap())
        }
    }
}

/**
 * Returns the IDs of [groups] with [id] shifted by [by] positions (e.g. `-1` up, `+1` down), or
 * `null` when [id] is missing, [by] is `0`, or the target position is out of bounds (G23, 03b §4).
 */
public fun movedGroupIds(groups: List<Group>, id: GroupId, by: Int): List<GroupId>? {
    if (by == 0) return null
    val ids = groups.map { it.id }.toMutableList()
    val from = ids.indexOf(id)
    val to = from + by
    if (from < 0 || to !in ids.indices) return null
    val moved = ids.removeAt(from)
    ids.add(to, moved)
    return ids.toList()
}

/**
 * Canonical Habit order matching SQLite `ORDER BY position, name, id` with UTF-8/code-point order
 * (03b §4).
 */
public val HABIT_ORDER: Comparator<Habit> = Comparator { a, b ->
    compareOrdered(
        posA = a.position,
        posB = b.position,
        nameA = a.name,
        nameB = b.name,
        idA = a.id.value,
        idB = b.id.value,
    )
}

/**
 * Canonical Group order matching SQLite `ORDER BY position, name, id` with UTF-8/code-point order
 * (03b §4).
 */
public val GROUP_ORDER: Comparator<Group> = Comparator { a, b ->
    compareOrdered(
        posA = a.position,
        posB = b.position,
        nameA = a.name,
        nameB = b.name,
        idA = a.id.value,
        idB = b.id.value,
    )
}

/**
 * Canonical Routine order matching SQLite `ORDER BY position, name, id` with UTF-8/code-point order
 * (03b §4).
 */
public val ROUTINE_ORDER: Comparator<Routine> = Comparator { a, b ->
    compareOrdered(
        posA = a.position,
        posB = b.position,
        nameA = a.name,
        nameB = b.name,
        idA = a.id.value,
        idB = b.id.value,
    )
}

/**
 * Maps each guest [phone] Group whose trimmed, case-folded name matches an [account] Group to the
 * winning account Group's ID (GU-05, G27, 03b §4).
 *
 * When the account has multiple Groups with the same folded name, the earliest one in
 * [GROUP_ORDER] wins.
 */
public fun sameNameJoins(account: List<Group>, phone: List<Group>): Map<GroupId, GroupId> {
    if (account.isEmpty() || phone.isEmpty()) return emptyMap()
    val accountByFolded = HashMap<String, GroupId>(account.size)
    for (group in account.sortedWith(GROUP_ORDER)) {
        accountByFolded.putIfAbsent(group.name.trimWhiteSpace().foldCase(), group.id)
    }
    val joins = LinkedHashMap<GroupId, GroupId>()
    for (group in phone) {
        val target = accountByFolded[group.name.trimWhiteSpace().foldCase()]
        if (target != null && target != group.id) {
            joins[group.id] = target
        }
    }
    return joins.toMap()
}

private fun compareOrdered(posA: Int, posB: Int, nameA: String, nameB: String, idA: String, idB: String): Int {
    val byPos = posA.compareTo(posB)
    if (byPos != 0) return byPos
    val byName = compareCodePoints(a = nameA, b = nameB)
    if (byName != 0) return byName
    return compareCodePoints(a = idA, b = idB)
}
