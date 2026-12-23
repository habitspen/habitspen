package com.habitspen.core.data

import com.habitspen.core.domain.groups.GroupNameProblem
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_GROUPS
import com.habitspen.core.domain.limits.MAX_GROUPS_STORED
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 6, 30)

/** The Group writes against Flutter's `groups_test.dart`, over a real file. Parity: TL-02, G16 to G24. */
public class GroupWritesTest {

    /** G16, G20. */
    @Test
    public fun `a new Group goes to the end of the list with its habits`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val read = store.habits.add(newHabit("Read")).saved()
            val run = store.habits.add(newHabit("Run")).saved()

            val mind = store.groups.add("Mind", setOf(read.id)).saved()
            val health = store.groups.add(" Health ", setOf(run.id)).saved()

            assertEquals(listOf("Mind", "Health"), store.requireSnapshot().groups.map { it.name })
            assertTrue(health.position > mind.position)
            assertEquals(listOf(mind.id, health.id), store.requireSnapshot().habits.map { it.groupId })
            assertIs<WriteProblem.GroupName>(store.groups.add("mind").refusedWith())
            assertIs<WriteProblem.GroupName>(store.groups.add("Completed").refusedWith())
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** SH-20: 128 live Groups, and 384 stored rows with the deleted ones. */
    @Test
    public fun `at 128 Groups or 384 stored rows a new one is refused`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            repeat(MAX_GROUPS) { store.groups.add("Group $it").saved() }
            assertEquals(LimitRefusal.Groups, store.groups.add("One more").refusedWith())

            val live = store.requireSnapshot().groups
            store.groups.delete(live.first().id).saved()
            var made = MAX_GROUPS
            while (made < MAX_GROUPS_STORED) {
                val group = store.groups.add("Extra $made").saved()
                made++
                store.groups.delete(group.id).saved()
            }

            assertEquals(LimitRefusal.GroupsStored, store.groups.add("Too many").refusedWith())
        }
    }

    /** G22. */
    @Test
    public fun `renaming keeps the habits and deleting ungroups them, archived ones too`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val read = store.habits.add(newHabit("Read")).saved()
            val old = store.habits.add(newHabit("Old")).saved()
            val health = store.groups.add("Health", setOf(read.id, old.id)).saved()
            store.habits.archive(old.id, TODAY).saved()

            val renamed = store.groups.rename(health.id, "Body").saved()
            assertEquals("Body", renamed.name)
            assertEquals(renamed.updatedAt, store.groups.rename(health.id, " Body ").saved().updatedAt)
            assertEquals(health.id, store.requireSnapshot().habits.first { it.id == read.id }.groupId)
            val missing = assertIs<WriteProblem.GroupName>(store.groups.rename(health.id, "").refusedWith())
            assertEquals(GroupNameProblem.Missing, missing.problem)

            store.groups.delete(health.id).saved()

            val snapshot = store.requireSnapshot()
            assertTrue(snapshot.groups.isEmpty())
            assertTrue(snapshot.habits.all { it.groupId == null })
            assertTrue(snapshot.habits.first { it.id == old.id }.isArchived)
            assertEquals(WriteResult.Gone, store.groups.delete(health.id))
            assertEquals(WriteResult.Gone, store.groups.rename(health.id, "x"))
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** G20, G23. */
    @Test
    public fun `moving touches only habits not already there, and Groups can be reordered`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val a = store.habits.add(newHabit("A")).saved()
            val b = store.habits.add(newHabit("B")).saved()
            val g = store.groups.add("G", setOf(a.id)).saved()
            val before = store.requireSnapshot().habits.first { it.id == a.id }.updatedAt

            store.groups.move(setOf(a.id, b.id), g.id).saved()

            val moved = store.requireSnapshot().habits.associateBy { it.id }
            assertEquals(before, moved.getValue(a.id).updatedAt)
            assertEquals(g.id, moved.getValue(b.id).groupId)
            store.groups.move(setOf(a.id), null).saved()
            assertNull(store.requireSnapshot().habits.first { it.id == a.id }.groupId)
            assertEquals(WriteResult.Gone, store.groups.move(setOf(a.id), GroupId("gone")))

            val h = store.groups.add("H").saved()
            store.groups.reorder(listOf(h.id, g.id)).saved()
            assertEquals(listOf("H", "G"), store.requireSnapshot().groups.map { it.name })
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    private fun newHabit(name: String): NewHabit =
        NewHabit(name = name, kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY)
}
