package com.habitspen.core.data

import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_POSITION
import com.habitspen.core.domain.limits.MAX_ROUTINES
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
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

/** The routine writes against Flutter's `repository_test.dart`, over a real file. Parity: E-04, E-05. */
public class RoutineWritesTest {

    /** E-04, E-05. */
    @Test
    public fun `a routine keeps its colour, times, days, sound, vibration and habits`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val run = store.habits.add(newHabit("Run")).saved()
            val water = store.habits.add(newHabit("Water")).saved()
            val anytime = store.routines.add(NewRoutine("Anytime"), emptySet()).saved()
            val fajr = store.routines.add(
                NewRoutine(
                    name = " Fajr ",
                    color = ColorKey.AQUA,
                    time = RoutineTime(start = LocalTime.of(5, 20), end = null),
                    ringDays = WeekdayMask.WEEKDAYS,
                    sound = RoutineSound.SUNRISE,
                    vibration = RoutineVibration.HEARTBEAT,
                ),
                setOf(run.id),
            ).saved()

            assertEquals(
                listOf(ColorKey.GRAY, null, WeekdayMask.EVERY_DAY, RoutineSound.CHIME, RoutineVibration.PULSE),
                listOf(anytime.color, anytime.time, anytime.ringDays, anytime.sound, anytime.vibration),
            )
            assertEquals("Fajr", fajr.name)
            assertTrue(fajr.position > anytime.position)
            val habits = store.requireSnapshot().habits.associateBy { it.id }
            assertEquals(listOf(fajr.id), habits.getValue(run.id).routineIds)
            assertTrue(habits.getValue(water.id).routineIds.isEmpty())
            assertEquals(water.updatedAt, habits.getValue(water.id).updatedAt)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** E-04: only changed rows get a new stamp. */
    @Test
    public fun `saving stamps the routine and only the habits whose membership changes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val stays = store.habits.add(newHabit("Stays")).saved()
            val leaves = store.habits.add(newHabit("Leaves")).saved()
            val joins = store.habits.add(newHabit("Joins")).saved()
            val routine = store.routines.add(NewRoutine("Morning"), setOf(stays.id, leaves.id)).saved()
            val before = store.requireSnapshot().habits.associateBy { it.id }

            val same = store.routines.save(routine.id, RoutineEdit(), habits = null).saved()
            assertEquals(routine.updatedAt, same.updatedAt)

            val timed = store.routines.save(
                routine.id,
                RoutineEdit(
                    name = " Dawn ",
                    time = Change(RoutineTime(start = LocalTime.of(6, 30), end = LocalTime.of(8, 0))),
                ),
                habits = setOf(stays.id, joins.id),
            ).saved()
            assertEquals("Dawn", timed.name)
            assertTrue(timed.updatedAt > routine.updatedAt)

            val after = store.requireSnapshot().habits.associateBy { it.id }
            assertEquals(before.getValue(stays.id).updatedAt, after.getValue(stays.id).updatedAt)
            assertTrue(after.getValue(leaves.id).routineIds.isEmpty())
            assertEquals(listOf(routine.id), after.getValue(joins.id).routineIds)

            val cleared = store.routines.save(routine.id, RoutineEdit(time = Change(null)), habits = null).saved()
            assertNull(cleared.time)
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** E-05: *Delete* keeps its habits. */
    @Test
    public fun `deleting a routine keeps its habits and journal entries without it`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val clock = testClock(TODAY)
        withStore(dispatcher, clock) { store, temp ->
            val habit = store.habits.add(newHabit("Read")).saved()
            val routine = store.routines.add(NewRoutine("Morning"), setOf(habit.id)).saved()
            val entryId = JournalEntryId("je-1")
            store.applyTurn {
                journals.put(Journal(JournalId("j"), "Journal", PaletteColor.ORANGE, isMain = true), dirty = false)
                journalEntries.put(
                    JournalEntry(
                        id = entryId,
                        journalId = JournalId("j"),
                        day = TODAY,
                        entryAt = Instant.ofEpochMilli(1_000),
                        body = "Slow start",
                        link = JournalLink.ToRoutine(routine.id),
                        updatedAt = 1,
                    ),
                    dirty = false,
                )
            }

            store.routines.delete(routine.id).saved()

            val snapshot = store.requireSnapshot()
            assertTrue(snapshot.routines.isEmpty())
            assertTrue(snapshot.habits.single().routineIds.isEmpty())
            var linked: JournalLink? = null
            store.applyTurn { linked = assertNotNull(reads.journalEntry(entryId)).link }
            assertNull(linked)
            assertEquals(WriteResult.Gone, store.routines.delete(routine.id))
            assertEquals(WriteResult.Gone, store.routines.save(routine.id, RoutineEdit(name = "x"), null))
            assertSameAsReopened(temp, dispatcher, clock, store)
        }
    }

    /** SH-20: 128 routines, and positions stay within 100,000. */
    @Test
    public fun `the 129th routine is refused and positions never pass 100000`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            store.applyTurn {
                for (i in 0 until MAX_ROUTINES - 1) {
                    routines.put(Routine(RoutineId("r$i"), "R$i", position = MAX_POSITION), dirty = false)
                }
            }

            val last = store.routines.add(NewRoutine("Last"), emptySet()).saved()
            val problem = store.routines.add(NewRoutine("One more"), emptySet()).refusedWith()

            assertEquals(MAX_POSITION, last.position)
            assertEquals(LimitRefusal.Routines, problem)
            assertEquals(MAX_ROUTINES, store.requireSnapshot().routines.size)
        }
    }

    private fun newHabit(name: String): NewHabit =
        NewHabit(name = name, kind = HabitKind.CHECK, weekdays = WeekdayMask.EVERY_DAY, startDate = TODAY)
}
