package com.habitspen.feature.today

import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The day as the screen gets it (T-02 to T-05, T-08, T-17;
 * `today_view_test.dart`, `today_calendar_polish_test.dart`).
 */
class TodayContentTest {

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun TodayBench.content(day: LocalDate = DAY, at: LocalTime = LocalTime.NOON): TodayUiState =
        todayContent(snapshot = snapshot(), now = DAY.atTime(at), day = day, monday = mondayOf(day))

    @Test
    fun `a habit in two cards needs only one row`() = today {
        habit("Run", look = HabitLook(routines = listOf(routine("Morning"), routine("Evening"))))
        val cards = content().routines.cards
        assertEquals(expected = 2, actual = cards.size)
        assertSame(expected = cards.first().rows.single(), actual = cards.last().rows.single())
    }

    @Test
    fun `before the store is open there is the right day and nothing on it`() {
        val empty = emptyToday(DAY)

        assertTrue(empty.isToday)
        assertNull(empty.empty)
        assertEquals(expected = DAY, actual = empty.weeks.days.getValue(mondayOf(DAY)).single { it.isToday }.day)
    }

    @Test
    fun `the calendar goes back eleven months, or to the first habit`() {
        val earliest = { start: LocalDate? ->
            var month: YearMonth? = null
            today {
                habit("Run", start = start ?: DAY)
                settle()
                month = content().weeks.earliestMonth
            }
            month
        }

        assertEquals(expected = YearMonth.of(2026, 1), actual = earliest(null))
        assertEquals(expected = YearMonth.of(2024, 3), actual = earliest(LocalDate.of(2024, 3, 15)))
    }

    @Test
    fun `the week strip goes from 53 weeks ago to 4 weeks ahead, or as far as the picked day`() = today {
        habit("Run", start = DAY)
        settle()
        val monday = mondayOf(DAY)

        val usual = content().weeks
        assertEquals(expected = monday.minusWeeks(53), actual = usual.first)
        assertEquals(expected = monday.plusWeeks(4), actual = usual.last)

        assertEquals(expected = monday.plusWeeks(20), actual = content(DAY.plusWeeks(20)).weeks.last)
        assertEquals(
            expected = mondayOf(LocalDate.of(2024, 3, 15)),
            actual = content(LocalDate.of(2024, 3, 15)).weeks.first,
        )
    }

    @Test
    fun `the strip shows scores, crowns and the days to come`() = today {
        val run = habit("Run", start = DAY.minusDays(2))
        val read = habit("Read", start = DAY.minusDays(1))
        store.logEntry(run, DAY.minusDays(2), 100)
        store.logEntry(run, DAY.minusDays(1), 100)
        store.logEntry(read, DAY.minusDays(1), 0)
        settle()

        val week = content().weeks.days.getValue(mondayOf(DAY)).associateBy { it.day }

        assertTrue(week.getValue(DAY.minusDays(2)).perfect)
        assertEquals(expected = 50, actual = week.getValue(DAY.minusDays(1)).score)
        assertEquals(expected = false, actual = week.getValue(DAY.minusDays(1)).perfect)
        assertTrue(week.getValue(DAY.plusDays(1)).isFuture)
    }

    @Test
    fun `a day to come shows no score and no values`() = today {
        val run = habit("Run")
        store.logEntry(run, DAY, 100)
        settle()

        val tomorrow = content(DAY.plusDays(1))

        assertNull(tomorrow.score.score)
        assertNull(tomorrow.grid.tiles.single().tile.value)
        assertEquals(expected = false, actual = tomorrow.grid.tiles.single().tile.streak.lit)
        assertNull(tomorrow.lastLeft)
    }

    @Test
    fun `an empty day says why`() = today {
        settle()
        assertEquals(expected = TodayEmpty.NO_HABITS, actual = content().empty)

        val sunday = habit("Sunday only", days = WeekdayMask.of(DayOfWeek.SUNDAY))
        settle()
        assertEquals(expected = TodayEmpty.NOTHING_SCHEDULED, actual = content().empty)
        assertNull(content(DAY.plusDays(4)).empty)

        store.habits.archive(sunday, DAY)
        settle()
        assertEquals(expected = TodayEmpty.NO_HABITS, actual = content().empty)
    }

    @Test
    fun `a card says what is left, what comes next and what is over`() = today {
        val morning = routine(name = "Morning", start = LocalTime.of(6, 30), end = LocalTime.of(8, 0))
        val midday = routine(name = "Midday reset", start = LocalTime.of(13, 0), end = LocalTime.of(17, 0))
        val evening = routine("Evening", LocalTime.of(21, 0))
        routine("Someday")
        val run = habit("Run", look = HabitLook(listOf(morning)))
        habit("Drink water", look = HabitLook(listOf(midday)))
        habit("Read", look = HabitLook(listOf(evening)))
        settle()
        val status = { at: LocalTime -> content(at = at).routines.cards.associate { it.name to it.status } }

        assertEquals(expected = RoutineStatus.Left(1), actual = status(LocalTime.of(12, 30)).getValue("Morning"))
        store.logEntry(run, DAY, 100)
        settle()

        val noon = status(LocalTime.of(12, 30))
        assertEquals(expected = RoutineStatus.Done, actual = noon.getValue("Morning"))
        assertEquals(expected = RoutineStatus.StartsIn(minutes = 30), actual = noon.getValue("Midday reset"))
        assertEquals(expected = RoutineStatus.Later, actual = noon.getValue("Evening"))
        assertEquals(expected = RoutineStatus.NoHabits, actual = noon.getValue("Someday"))
        assertEquals(
            expected = "Midday reset",
            actual = content(at = LocalTime.of(12, 30)).routines.let { it.cards[it.first].name },
        )
        val tomorrow = content(DAY.plusDays(1)).routines.cards.filter { it.total > 0 }
        assertTrue(tomorrow.all { it.status == RoutineStatus.Later })
        assertNull(content(DAY.minusDays(1)).routines.current)
    }

    @Test
    fun `an open card has the habits due that day`() = today {
        val morning = routine("Morning", LocalTime.of(6, 30))
        val run = habit("Run", look = HabitLook(listOf(morning)))
        habit("Sunday only", days = WeekdayMask.of(DayOfWeek.SUNDAY), look = HabitLook(listOf(morning)))
        store.logEntry(run, DAY, 100)
        settle()

        val card = content().routines.cards.single()

        assertEquals(expected = listOf("Run" to true), actual = card.rows.map { it.name to it.done })
        assertEquals(expected = 1, actual = card.finished)
        assertTrue(card.allDone)
    }

    @Test
    fun `a Tile's possible steps stay inside its part`() {
        val tiles = listOf(
            tileOf("Alpha"),
            tileOf("Delta", value = 100),
            tileOf("Bravo"),
            tileOf("Echo", value = 100),
            tileOf("Charlie"),
            tileOf("Health", group = "health"),
        )

        val steps = stepsOf(tiles).mapKeys { it.key.value }

        assertEquals(expected = listOf(1), actual = steps["Alpha"])
        assertEquals(expected = listOf(-1, 1), actual = steps["Bravo"])
        assertEquals(expected = listOf(-1), actual = steps["Charlie"])
        assertEquals(expected = listOf(1), actual = steps["Delta"])
        assertEquals(expected = listOf(-1), actual = steps["Echo"])
        assertEquals(expected = emptyList(), actual = steps["Health"])
        for ((name, ways) in steps) {
            val habit = tiles.first { it.id.value == name }.id
            val possible = listOf(-1, 1).filter { steppedOrder(tiles, habit, it) != null }
            assertEquals(expected = possible, actual = ways, message = name)
        }
    }
}
