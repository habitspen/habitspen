package com.habitspen.core.data

import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.domain.scoring.Plan
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

private val TODAY: LocalDate = LocalDate.of(2026, 6, 30)

/**
 * K7 (03b §2.3): a change of weekdays alters no earlier day, and the one that can't keep the past
 * within 60 schedule parts is declined and changes nothing.
 */
public class KeepThePastTest {

    @Test
    public fun `a change of weekdays leaves every earlier day as it was`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            val added = store.habits.add(
                NewHabit("Read", HabitKind.CHECK, WeekdayMask.EVERY_DAY, TODAY.minusDays(100)),
            ).saved()

            val saved = store.habits.save(added.id, HabitEdit(weekdays = WeekdayMask.WEEKENDS), TODAY).saved()

            assertSameDaysBefore(before = added, after = saved, day = TODAY)
            assertEquals(WeekdayMask.WEEKENDS, saved.currentWeekdays)
        }
    }

    @Test
    public fun `from the 61st part on the schedule is shortened without moving a day`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            // 60 parts, a week apart, alternating between two sets; one of them repeats its neighbour.
            val start = TODAY.minusWeeks(MAX_SCHEDULE_SEGMENTS.toLong())
            val schedule = List(MAX_SCHEDULE_SEGMENTS) { week ->
                val days = if (week % 2 == 0 || week == 3) WeekdayMask.WEEKDAYS else WeekdayMask.WEEKENDS
                ScheduleSegment(start.plusWeeks(week.toLong()), days)
            }
            val habit = longHabit(start, schedule)
            store.applyTurn { habits.put(habit, dirty = false) }

            val saved = store.habits.save(habit.id, HabitEdit(weekdays = WeekdayMask.EVERY_DAY), TODAY).saved()

            assertTrue(saved.schedule.size <= MAX_SCHEDULE_SEGMENTS)
            assertSameDaysBefore(before = habit, after = saved, day = TODAY)
            assertEquals(WeekdayMask.EVERY_DAY, saved.currentWeekdays)
        }
    }

    @Test
    public fun `a change that can't keep the past is declined and nothing changes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher, testClock(TODAY)) { store, _ ->
            // 60 parts, a week apart, no two neighbours alike: nothing can be dropped.
            val start = TODAY.minusWeeks(MAX_SCHEDULE_SEGMENTS.toLong())
            val schedule = List(MAX_SCHEDULE_SEGMENTS) { week ->
                val days = if (week % 2 == 0) WeekdayMask.WEEKDAYS else WeekdayMask.WEEKENDS
                ScheduleSegment(start.plusWeeks(week.toLong()), days)
            }
            val habit = longHabit(start, schedule)
            store.applyTurn { habits.put(habit, dirty = false) }

            val problem = store.habits.save(
                habit.id,
                HabitEdit(name = "Renamed", weekdays = WeekdayMask.EVERY_DAY),
                TODAY,
            ).refusedWith()

            assertEquals("Long", assertIs<WriteProblem.DaysCantChange>(problem).habitName)
            assertEquals(habit, store.requireSnapshot().habits.single())

            // Everything else can still be saved.
            val renamed = store.habits.save(habit.id, HabitEdit(name = "Renamed"), TODAY).saved()
            assertEquals(habit.schedule, renamed.schedule)
        }
    }

    private fun longHabit(start: LocalDate, schedule: List<ScheduleSegment>): Habit = Habit(
        id = HabitId("long"),
        name = "Long",
        kind = HabitKind.CHECK,
        startDate = start,
        schedule = schedule,
        updatedAt = 1L,
    )

    private fun assertSameDaysBefore(before: Habit, after: Habit, day: LocalDate) {
        val old = Plan(before)
        val new = Plan(after)
        var current = before.startDate
        while (current.isBefore(day)) {
            assertEquals(old.isScheduled(current), new.isScheduled(current), "$current")
            current = current.plusDays(1)
        }
    }
}
