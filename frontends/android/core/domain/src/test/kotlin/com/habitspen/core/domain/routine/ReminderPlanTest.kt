package com.habitspen.core.domain.routine

import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val START: LocalDate = LocalDate.of(2026, 3, 2)
private val EARLY: LocalTime = LocalTime.of(6, 30)
private val WORKDAYS: List<DayOfWeek> = DayOfWeek.entries.take(5)

/** What rings on which day, case by case as in Flutter's `reminders_test.dart` (R-01, R-02). */
public class ReminderPlanTest {

    private fun habit(
        id: String,
        routines: List<String> = emptyList(),
        days: WeekdayMask = WeekdayMask.EVERY_DAY,
        reminder: LocalTime? = null,
        isArchived: Boolean = false,
        kind: HabitKind = HabitKind.CHECK,
    ): Habit = Habit(
        id = HabitId(id),
        name = "Habit $id",
        kind = kind,
        startDate = START,
        schedule = listOf(ScheduleSegment(START, days)),
        routineIds = routines.map(::RoutineId),
        reminderTime = reminder,
        archivedOn = START.takeIf { isArchived },
    )

    private fun routine(id: String, start: LocalTime? = EARLY, days: WeekdayMask = WeekdayMask.EVERY_DAY): Routine =
        Routine(
            id = RoutineId(id),
            name = "Routine $id",
            time = start?.let { RoutineTime(it) },
            ringDays = days,
            sound = RoutineSound.SUNRISE,
            vibration = RoutineVibration.HEARTBEAT,
        )

    @Test
    public fun `a Routine rings on its days and names its habits`() {
        val habits = listOf(
            habit("1", listOf("r")),
            habit("2", listOf("r")),
            habit("3", listOf("r"), isArchived = true),
        )
        val plan = planReminders(habits, listOf(routine("r", days = WeekdayMask.WEEKDAYS)))

        assertEquals(0, plan.skipped)
        assertEquals(WORKDAYS, plan.reminders.map { it.weekday })
        assertEquals(
            PlannedReminder(
                target = ReminderTarget.OfRoutine(RoutineId("r")),
                weekday = DayOfWeek.MONDAY,
                time = EARLY,
                title = "Routine r",
                body = ReminderBody.Names(first = listOf("Habit 1", "Habit 2"), more = 0),
                ring = RingKind.Routine(sound = RoutineSound.SUNRISE, vibration = RoutineVibration.HEARTBEAT),
            ),
            plan.reminders.first(),
        )
    }

    @Test
    public fun `a day names only the habits due then, and is silent without one`() {
        val habits = listOf(
            habit("a", listOf("r"), days = WeekdayMask.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)),
            habit("b", listOf("r"), days = WeekdayMask.of(DayOfWeek.TUESDAY)),
        )
        val plan = planReminders(habits, listOf(routine("r")))

        assertEquals(
            mapOf(DayOfWeek.MONDAY to "Habit a", DayOfWeek.TUESDAY to "Habit b", DayOfWeek.WEDNESDAY to "Habit a"),
            plan.reminders.associate { it.weekday to (it.body as ReminderBody.Names).first.single() },
        )
    }

    @Test
    public fun `up to four habits are named, of more the first three`() {
        fun namesOf(count: Int): ReminderBody {
            val habits = (1..count).map { habit("$it", listOf("r")) }
            return planReminders(habits, listOf(routine("r"))).reminders.first().body
        }

        assertEquals(ReminderBody.Names(listOf("Habit 1", "Habit 2", "Habit 3", "Habit 4"), more = 0), namesOf(4))
        assertEquals(ReminderBody.Names(listOf("Habit 1", "Habit 2", "Habit 3"), more = 2), namesOf(5))
    }

    @Test
    public fun `without a time, a day or a live habit a Routine is silent`() {
        val routines = listOf(
            routine("any", start = null),
            routine("muted", days = WeekdayMask.NONE),
            routine("empty"),
            routine("archived"),
        )
        val habits = listOf(habit("1", listOf("any", "muted")), habit("2", listOf("archived"), isArchived = true))

        assertEquals(ReminderPlan(reminders = emptyList(), skipped = 0), planReminders(habits, routines))
        assertEquals(listOf(false, false, true, true), routines.map { it.rings })
    }

    @Test
    public fun `a habit's own reminder rings beside its Routine's`() {
        val habit = habit("same", listOf("same"), days = WeekdayMask.WEEKENDS, reminder = LocalTime.of(21, 30))
        val plan = planReminders(listOf(habit), listOf(routine("same")))

        assertEquals(4, plan.reminders.size)
        val own = plan.reminders.filter { it.target is ReminderTarget.OfHabit }
        assertEquals(listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), own.map { it.weekday })
        assertEquals(setOf(LocalTime.of(21, 30)), own.map { it.time }.toSet())
        assertTrue(own.all { it.body == ReminderBody.TimeForHabit && it.ring == RingKind.Habit })
    }

    @Test
    public fun `an Avoid habit checks in, an archived one says nothing`() {
        val habits = listOf(
            habit("a", reminder = EARLY, kind = HabitKind.AVOID),
            habit("b", reminder = EARLY, isArchived = true),
        )
        val plan = planReminders(habits, emptyList())

        assertEquals(7, plan.reminders.size)
        assertTrue(plan.reminders.all { it.body == ReminderBody.CheckIn })
    }

    @Test
    public fun `over 450 the Routines stay, then the earliest habits`() {
        val monday = WeekdayMask.of(DayOfWeek.MONDAY)
        fun reminders(count: Int) = (0 until count).map {
            habit(
                "h${it.toString().padStart(length = 3, padChar = '0')}",
                listOf("r"),
                days = monday,
                reminder = LocalTime.MIDNIGHT.plusMinutes(count - it.toLong()),
            )
        }
        assertEquals(0, planReminders(reminders(449), listOf(routine("r"))).skipped)

        val plan = planReminders(reminders(451), listOf(routine("r", start = LocalTime.of(23, 0))))
        assertEquals(MAX_REMINDERS, plan.reminders.size)
        assertEquals(2, plan.skipped)
        assertTrue(plan.reminders.first().target is ReminderTarget.OfRoutine)
        // The first two habits have the latest times.
        val kept = plan.reminders.map { it.target }
        assertFalse(ReminderTarget.OfHabit(HabitId("h000")) in kept)
        assertFalse(ReminderTarget.OfHabit(HabitId("h001")) in kept)
        assertTrue(ReminderTarget.OfHabit(HabitId("h450")) in kept)
    }
}
