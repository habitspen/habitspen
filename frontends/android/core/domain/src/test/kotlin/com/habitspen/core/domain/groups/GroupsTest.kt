package com.habitspen.core.domain.groups

import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testing.SharedFiles
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import java.time.LocalDate
import kotlin.test.Test

/**
 * Verifies Group naming, parts, Reorder mode, canonical comparators, same-name joins, and server
 * schema constants (SH-19, T-11, TL-03, GU-05, 03b §4, §5).
 */
public class GroupsTest {

    private val start: LocalDate = LocalDate.of(2026, 12, 1)
    private val health: Group = Group(id = GroupId("g-health"), name = "Health", position = 0)
    private val mind: Group = Group(id = GroupId("g-mind"), name = "Mind", position = 1)
    private val later: Group = Group(id = GroupId("g-later"), name = "Later", position = 2)

    private fun habit(id: String, groupId: GroupId? = null, name: String = id, position: Int = 0): Habit = Habit(
        id = HabitId(id),
        name = name,
        kind = HabitKind.CHECK,
        startDate = start,
        schedule = listOf(ScheduleSegment(start, WeekdayMask.EVERY_DAY)),
        groupId = groupId,
        position = position,
    )

    @Test
    public fun `groupNameProblem checks missing, 40-code-point cap, reserved Completed, and duplicates`() {
        assertEquals(GroupNameProblem.Missing, groupNameProblem("  \u00A0\uFEFF ", emptyList()))
        assertNull(groupNameProblem("a".repeat(40), emptyList()))
        assertEquals(GroupNameProblem.TooLong, groupNameProblem("a".repeat(41), emptyList()))

        // Emoji count as Unicode code points (🏃 = 1 cp, 👍🏽 = 2 cp).
        assertNull(groupNameProblem("🏃".repeat(40), emptyList()))
        assertEquals(GroupNameProblem.TooLong, groupNameProblem("🏃".repeat(41), emptyList()))
        assertNull(groupNameProblem("👍🏽".repeat(20), emptyList()))
        assertEquals(GroupNameProblem.TooLong, groupNameProblem("👍🏽".repeat(20) + "a", emptyList()))

        for (reserved in listOf("Completed", "completed", " COMPLETED ")) {
            assertEquals(GroupNameProblem.Reserved, groupNameProblem(reserved, emptyList()))
        }

        assertEquals(GroupNameProblem.Taken(health), groupNameProblem(" HEALTH ", listOf(health)))

        // Dart foldCase maps İstanbul -> istanbul (no combining dot).
        val istanbul = Group(id = GroupId("g-ist"), name = "istanbul")
        assertEquals(GroupNameProblem.Taken(istanbul), groupNameProblem("İstanbul", listOf(istanbul)))

        // Renaming a Group to its own name in other capitals is allowed; clashing with another is not.
        assertNull(groupNameProblem("HEALTH", listOf(health), renaming = health.id))
        assertEquals(
            GroupNameProblem.Taken(mind),
            groupNameProblem("mind", listOf(health, mind), renaming = health.id),
        )
    }

    @Test
    public fun `habitParts, inParts, and liveGroupId order ungrouped first and keep empty groups on Tiles only`() {
        val groupA = Group(id = GroupId("ga"), name = "A", position = 0)
        val empty = Group(id = GroupId("ge"), name = "Empty", position = 1)
        val groupB = Group(id = GroupId("gb"), name = "B", position = 2)
        val habits = listOf(
            habit("1", groupB.id),
            habit("2", null),
            habit("3", groupA.id),
            habit("4", GroupId("gone")),
            habit("5", groupB.id),
        )

        assertNull(liveGroupId(habit("x", GroupId("gone")), setOf(groupA.id)))
        assertNull(liveGroupId(habit("x", null), setOf(groupA.id)))
        assertEquals(groupA.id, liveGroupId(habit("x", groupA.id), setOf(groupA.id)))

        val tiles = habitParts(habits, listOf(groupA, empty, groupB), keepEmptyGroups = true) { it.groupId }
        assertEquals(listOf("ungrouped", "ga", "ge", "gb"), tiles.map { it.key })
        assertEquals(listOf("2", "4"), tiles[0].items.map { it.id.value })
        assertEquals(listOf("3"), tiles[1].items.map { it.id.value })
        assertEquals(emptyList<Habit>(), tiles[2].items)
        assertEquals(listOf("1", "5"), tiles[3].items.map { it.id.value })

        val today = habitParts(habits, listOf(groupA, empty, groupB), keepEmptyGroups = false) { it.groupId }
        assertEquals(listOf("ungrouped", "ga", "gb"), today.map { it.key })

        // No ungrouped habits -> no ungrouped part.
        val groupedOnly = habitParts(listOf(habit("1", groupA.id)), listOf(groupA)) { it.groupId }
        assertEquals(listOf("ga"), groupedOnly.map { it.key })

        // inParts flattens parts stably for Today's sections.
        assertEquals(
            listOf("2", "4", "3", "1", "5"),
            inParts(habits, listOf(groupA, empty, groupB)) { it.groupId }.map { it.id.value },
        )
    }

    @Test
    public fun `reorderLines and reorderResult move habits across headings and reorder headings`() {
        val habits = listOf(
            habit("loose"),
            habit("run", health.id),
            habit("walk", health.id),
            habit("read", mind.id),
        )
        val groups = listOf(health, mind)
        val lines = reorderLines(habits, groups)

        assertEquals(
            listOf("loose", health.id.value, "run", "walk", mind.id.value, "read"),
            lines.map { line ->
                when (line) {
                    is ReorderLine.HabitLine -> line.habit.id.value
                    is ReorderLine.Heading -> line.group.id.value
                }
            },
        )

        // Move "loose" (0) down to index 1 (below Health heading): joins Health.
        assertEquals(
            ReorderResult.Habits(
                order = listOf(HabitId("loose"), HabitId("run"), HabitId("walk"), HabitId("read")),
                groupOf = mapOf(
                    HabitId("loose") to health.id,
                    HabitId("run") to health.id,
                    HabitId("walk") to health.id,
                    HabitId("read") to mind.id,
                ),
            ),
            reorderResult(lines, from = 0, to = 1),
        )

        // Move "read" (5) up to index 4 (above Mind heading): joins Health.
        val movedUp = checkNotNull(reorderResult(lines, from = 5, to = 4)) as ReorderResult.Habits
        assertEquals(health.id, movedUp.groupOf[HabitId("read")])
        assertEquals(
            listOf(HabitId("loose"), HabitId("run"), HabitId("walk"), HabitId("read")),
            movedUp.order,
        )

        // Move "run" (2) up to index 0 (above Health heading): becomes ungrouped.
        val toUngrouped = checkNotNull(reorderResult(lines, from = 2, to = 0)) as ReorderResult.Habits
        assertNull(toUngrouped.groupOf[HabitId("run")])

        // Move Mind heading (4) up to index 1 (above Health heading): reorders Groups.
        assertEquals(
            ReorderResult.Groups(listOf(mind.id, health.id)),
            reorderResult(lines, from = 4, to = 1),
        )

        // Moving Mind heading (4) to index 3 stays after Health heading -> unchanged -> null.
        assertNull(reorderResult(lines, from = 4, to = 3))

        // Out-of-bounds or no-op moves return null.
        assertNull(reorderResult(lines, from = -1, to = 1))
        assertNull(reorderResult(lines, from = 0, to = lines.size))
        assertNull(reorderResult(lines, from = 2, to = 2))
    }

    @Test
    public fun `movedGroupIds swaps with neighbour and returns null at ends or invalid inputs`() {
        val groups = listOf(health, mind, later)
        assertEquals(listOf(mind.id, health.id, later.id), movedGroupIds(groups, mind.id, by = -1))
        assertEquals(listOf(health.id, later.id, mind.id), movedGroupIds(groups, mind.id, by = 1))
        assertNull(movedGroupIds(groups, health.id, by = -1))
        assertNull(movedGroupIds(groups, later.id, by = 1))
        assertNull(movedGroupIds(groups, GroupId("missing"), by = 1))
        assertNull(movedGroupIds(groups, mind.id, by = 0))
    }

    @Test
    public fun `HABIT_ORDER, GROUP_ORDER, and ROUTINE_ORDER sort by position, code-point name, then ID`() {
        val emoji = "\uD83D\uDE00" // U+1F600 (> U+E000 in UTF-8/code-point order)
        val privateUse = "\uE000"

        val habits = listOf(
            habit("h-b", name = "Same", position = 1),
            habit("h-a", name = "Same", position = 1),
            habit("h-emoji", name = emoji, position = 0),
            habit("h-pua", name = privateUse, position = 0),
        )
        assertEquals(
            listOf("h-pua", "h-emoji", "h-a", "h-b"),
            habits.sortedWith(HABIT_ORDER).map { it.id.value },
        )

        val groups = listOf(
            Group(id = GroupId("g-2"), name = "Alpha", position = 0),
            Group(id = GroupId("g-1"), name = "Alpha", position = 0),
            Group(id = GroupId("g-pos"), name = "AAA", position = 1),
        )
        assertEquals(
            listOf("g-1", "g-2", "g-pos"),
            groups.sortedWith(GROUP_ORDER).map { it.id.value },
        )

        val routines = listOf(
            Routine(id = RoutineId("r-emoji"), name = emoji, position = 0),
            Routine(id = RoutineId("r-pua"), name = privateUse, position = 0),
            Routine(id = RoutineId("r-late"), name = "A", position = 2),
        )
        assertEquals(
            listOf("r-pua", "r-emoji", "r-late"),
            routines.sortedWith(ROUTINE_ORDER).map { it.id.value },
        )
    }

    @Test
    public fun `sameNameJoins maps phone groups to the first account group in GROUP_ORDER`() {
        val accountSecond = Group(id = GroupId("acc-2"), name = "Health", position = 2)
        val accountFirst = Group(id = GroupId("acc-1"), name = " health ", position = 0)
        val accountIstanbul = Group(id = GroupId("acc-ist"), name = "istanbul", position = 1)

        val phoneHealth = Group(id = GroupId("phone-health"), name = "HEALTH", position = 0)
        val phoneIstanbul = Group(id = GroupId("phone-ist"), name = "İstanbul", position = 1)
        val phoneUnique = Group(id = GroupId("phone-mind"), name = "Mind", position = 2)

        assertEquals(
            mapOf(
                phoneHealth.id to accountFirst.id,
                phoneIstanbul.id to accountIstanbul.id,
            ),
            sameNameJoins(
                account = listOf(accountSecond, accountIstanbul, accountFirst),
                phone = listOf(phoneHealth, phoneIstanbul, phoneUnique),
            ),
        )
        assertEquals(
            emptyMap<GroupId, GroupId>(),
            sameNameJoins(account = emptyList(), phone = listOf(phoneHealth)),
        )
        assertEquals(
            emptyMap<GroupId, GroupId>(),
            sameNameJoins(account = listOf(accountFirst), phone = emptyList()),
        )
    }

    @Test
    public fun `MAX_GROUP_NAME and MAX_SYNC_GROUP_NAME match backend schemas`() {
        val schemas = SharedFiles.readBackendText("schemas.py")
        assertEquals(schemas.parseStringMaxLength("GroupName"), MAX_GROUP_NAME)
        assertEquals(schemas.parseStringMaxLength("SyncGroupName"), MAX_SYNC_GROUP_NAME)
    }

    private fun String.parseStringMaxLength(typeName: String): Int {
        val regex = Regex(
            """^$typeName\s*=.*StringConstraints\([^)]*max_length\s*=\s*([0-9_]+)""",
            RegexOption.MULTILINE,
        )
        val match = checkNotNull(regex.find(this)) { "Could not locate StringConstraints max_length for `$typeName`" }
        return match.groupValues[1].replace(oldValue = "_", newValue = "").toInt()
    }
}
