package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 6, 30)

/**
 * The habit writes against Flutter's `repository_test.dart` and `groups_test.dart`, over a real
 * file, each leaving the patched snapshot equal to a freshly loaded one. Parity: TL-05, TL-07, SH-20.
 */
public class HabitWritesTest {

    /** TL-05, G21. */
    @Test
    public fun `a new habit goes to the end of the order, and a new Group is made with it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val first = store.habits.add(newHabit("  Read  ")).saved()
            val second = store.habits.add(newHabit("Run"), newGroup = " Health ").saved()

            assertEquals("Read", first.name)
            assertTrue(second.position > first.position)
            val group = store.requireSnapshot().groups.single()
            assertEquals("Health", group.name)
            assertEquals(group.id, second.groupId)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** G16: the Group's name is judged before anything is written. */
    @Test
    public fun `a new Group with a refused name writes neither the Group nor the habit`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            val problem = store.habits.add(newHabit("Read"), newGroup = "Completed").refusedWith()

            assertTrue(problem is WriteProblem.GroupName)
            assertTrue(store.requireSnapshot().habits.isEmpty())
            assertTrue(store.requireSnapshot().groups.isEmpty())
        }
    }

    /** TL-05. */
    @Test
    public fun `saving writes only what changed and stamps it newer`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val added = store.habits.add(newHabit("Read")).saved()

            val untouched = store.habits.save(added.id, HabitEdit(), TODAY).saved()
            assertEquals(added.updatedAt, untouched.updatedAt)

            val renamed = store.habits.save(added.id, HabitEdit(name = " Read more "), TODAY).saved()
            assertEquals("Read more", renamed.name)
            assertEquals(added.schedule, renamed.schedule)
            assertTrue(renamed.updatedAt > added.updatedAt)

            val reminded = store.habits.save(
                added.id,
                HabitEdit(reminderTime = Change(LocalTime.of(7, 30)), color = ColorKey.GREEN, icon = IconKey("book")),
                TODAY,
            ).saved()
            assertEquals(LocalTime.of(7, 30), reminded.reminderTime)
            assertEquals("Read more", reminded.name)
            val off = store.habits.save(added.id, HabitEdit(reminderTime = Change(null)), TODAY).saved()
            assertNull(off.reminderTime)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** `stage-b.md §9.1`: a row changed elsewhere keeps the fields the person didn't touch. */
    @Test
    public fun `saving keeps a field that changed after the editor opened`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            val added = store.habits.add(newHabit("Read")).saved()
            store.habits.setTileSize(added.id, TileSize.WIDE).saved()

            val saved = store.habits.save(added.id, HabitEdit(name = "Read more"), TODAY).saved()

            assertEquals(TileSize.WIDE, saved.tileSize)
        }
    }

    /** `stage-b.md §9.1`: a habit deleted meanwhile is not brought back. */
    @Test
    public fun `writes on a deleted habit answer gone and write nothing`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            val added = store.habits.add(newHabit("Read")).saved()
            store.habits.delete(added.id).saved()

            assertEquals(WriteResult.Gone, store.habits.save(added.id, HabitEdit(name = "x"), TODAY))
            assertEquals(WriteResult.Gone, store.habits.archive(added.id, TODAY))
            assertEquals(WriteResult.Gone, store.habits.restore(added.id))
            assertEquals(WriteResult.Gone, store.habits.delete(added.id))
            assertEquals(WriteResult.Gone, store.habits.setTileSize(added.id, TileSize.WIDE))
            assertTrue(store.requireSnapshot().habits.isEmpty())
        }
    }

    /** TL-07. */
    @Test
    public fun `archiving keeps history and restoring brings the habit back`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val added = store.habits.add(newHabit("Read")).saved()
            val yesterday = TODAY.minusDays(1)
            store.logEntry(added.id, yesterday, 100).saved()

            store.habits.archive(added.id, TODAY).saved()
            assertEquals(0, store.requireSnapshot().dayView(TODAY).totals.due)
            assertEquals(100.0, store.requireSnapshot().dayView(yesterday).totals.score)

            store.habits.restore(added.id).saved()
            assertEquals(1, store.requireSnapshot().dayView(TODAY).totals.due)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** SH-20: Flutter refuses a restore when 512 habits are active. */
    @Test
    public fun `restoring at the limit is refused and the habit stays archived`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            val archived = store.habits.add(newHabit("Old")).saved()
            store.habits.archive(archived.id, TODAY).saved()
            store.applyTurn {
                for (i in 0 until MAX_ACTIVE_HABITS) {
                    habits.put(archived.copy(id = HabitId("h$i"), archivedOn = null, position = i + 1), dirty = false)
                }
            }

            val problem = store.habits.restore(archived.id).refusedWith()

            assertEquals(LimitRefusal.ActiveHabits(LimitRefusal.Action.RESTORE), problem)
            assertTrue(store.requireSnapshot().habits.first { it.id == archived.id }.isArchived)
        }
    }

    /** TL-07. */
    @Test
    public fun `deleting removes the log and unlinks journal entries, which stay`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val gone = store.habits.add(newHabit("Read")).saved()
            val kept = store.habits.add(newHabit("Walk")).saved()
            val entryId = JournalEntryId("je-1")
            store.applyTurn {
                journals.put(Journal(JournalId("j"), "Journal", PaletteColor.ORANGE, isMain = true), dirty = false)
                journalEntries.put(
                    JournalEntry(
                        id = entryId,
                        journalId = JournalId("j"),
                        day = TODAY,
                        entryAt = Instant.ofEpochMilli(1_000),
                        body = "Two chapters",
                        link = JournalLink.ToHabit(gone.id),
                        updatedAt = 1,
                    ),
                    dirty = false,
                )
            }
            for (back in 0L..80L) {
                store.logEntry(gone.id, TODAY.minusDays(back), 100, note = "n").saved()
            }
            store.logEntry(kept.id, TODAY, 100).saved()

            assertEquals("Read", store.habits.delete(gone.id).saved().name)

            val snapshot = store.requireSnapshot()
            assertEquals(listOf(kept.id), snapshot.habits.map { it.id })
            assertNull(snapshot.logs[gone.id])
            assertTrue(snapshot.notedDays.isEmpty())
            var linked: JournalLink? = null
            var body: String? = null
            store.applyTurn {
                val entry = assertNotNull(reads.journalEntry(entryId))
                linked = entry.link
                body = entry.body
            }
            assertNull(linked)
            assertEquals("Two chapters", body)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** TL-03, G23. */
    @Test
    public fun `arranging sets the order and each habit's Group, touching only what moved`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val a = store.habits.add(newHabit("A")).saved()
            val b = store.habits.add(newHabit("B")).saved()
            val c = store.habits.add(newHabit("C")).saved()
            val group = store.groups.add("G", setOf(a.id)).saved()

            store.habits.arrange(listOf(c.id, b.id, a.id), mapOf(c.id to null, b.id to group.id)).saved()

            val after = store.requireSnapshot().habits
            assertEquals(listOf("C", "B", "A"), after.map { it.name })
            assertEquals(listOf(null, group.id, group.id), after.map { it.groupId })

            store.habits.arrange(after.map { it.id }, emptyMap()).saved()
            assertEquals(after.map { it.updatedAt }, store.requireSnapshot().habits.map { it.updatedAt })
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    private fun newHabit(name: String): NewHabit =
        NewHabit(name = name, kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY)
}
