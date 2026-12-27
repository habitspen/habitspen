package com.habitspen.feature.today

import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.model.FIRST_DAY
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What Today writes and when it moves on by itself (T-04, T-07, T-08, T-09, T-12, T-14, T-20). */
class TodayViewModelTest {

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a tick saves 100 and the next one takes it back`() = today {
        val run = habit("Run")

        tick(run)
        assertEquals(expected = 100, actual = valueOn(run, DAY))
        assertEquals(expected = TileStreak(count = 1, lit = true), actual = tile(run).streak)

        tick(run)
        assertNull(valueOn(run, DAY))
        assertEquals(expected = TileStreak(count = 0, lit = false), actual = tile(run).streak)
    }

    @Test
    fun `clean, slip and slip again keep the streak of the days before`() = today {
        val sugar = habit("No sugar", HabitKind.AVOID)
        for (back in 1L..3L) store.logEntry(sugar, DAY.minusDays(back), 100)
        settle()

        send(TodayEvent.SetValue(sugar, value = 100, celebrate = false))
        assertEquals(expected = TileStreak(count = 4, lit = true), actual = tile(sugar).streak)

        send(TodayEvent.SetValue(sugar, value = 0, celebrate = false))
        assertEquals(expected = 0, actual = valueOn(sugar, DAY))
        assertEquals(expected = TileStreak(count = 0, lit = false), actual = tile(sugar).streak)

        send(TodayEvent.SetValue(sugar, value = 0, celebrate = false))
        assertNull(valueOn(sugar, DAY))
        assertEquals(expected = TileStreak(count = 3, lit = false), actual = tile(sugar).streak)
    }

    @Test
    fun `a percentage of 0 clears the day`() = today {
        val read = habit("Read", HabitKind.PERCENT)
        for (back in 1L..3L) store.logEntry(read, DAY.minusDays(back), 100)
        settle()

        send(TodayEvent.SetValue(read, value = 45, celebrate = false))
        assertEquals(expected = 45, actual = valueOn(read, DAY))
        assertEquals(expected = 4, actual = tile(read).streak.count)

        send(TodayEvent.SetValue(read, value = 0, celebrate = false))
        assertNull(valueOn(read, DAY))
        assertEquals(expected = TileStreak(count = 3, lit = false), actual = tile(read).streak)
    }

    @Test
    fun `a past day can be edited and a day to come cannot`() = today {
        val run = habit("Run")

        send(TodayEvent.PickDay(DAY.minusDays(2)))
        tick(run)
        assertEquals(expected = 100, actual = valueOn(run, DAY.minusDays(2)))
        assertNull(valueOn(run, DAY))

        send(TodayEvent.PickDay(DAY.plusDays(2)))
        assertTrue(state.isFuture)
        tick(run)
        assertNull(valueOn(run, DAY.plusDays(2)))
    }

    @Test
    fun `clearing an entry with a note offers Undo, which brings both back`() = today {
        val run = habit("Run")
        store.logEntry(run, DAY, 100, "River 5k")
        settle()

        tick(run)
        assertEquals(expected = TodayNotice.Cleared("Run"), actual = state.notice?.notice)
        assertNull(valueOn(run, DAY))

        send(TodayEvent.UndoClear)
        assertEquals(expected = 100, actual = valueOn(run, DAY))
        assertTrue(snapshot().dayView(DAY).items.single().hasNote)
    }

    @Test
    fun `clearing an entry without a note says nothing`() = today {
        val run = habit("Run")
        store.logEntry(run, DAY, 100, "  ")
        settle()

        tick(run)

        assertNull(state.notice)
    }

    @Test
    fun `a notice is said once`() = today {
        val run = habit("Run")
        store.logEntry(run, DAY, 100, "River 5k")
        settle()
        tick(run)
        val said = checkNotNull(state.notice)

        send(TodayEvent.NoticeShown(said.id))
        assertNull(state.notice)

        send(TodayEvent.UndoClear)
        tick(run)
        assertEquals(expected = said.id + 1, actual = state.notice?.id)
    }

    @Test
    fun `at midnight Today moves on by itself, and a picked day stays`() = today(LocalTime.of(23, 59)) {
        val run = habit("Run")
        store.logEntry(run, DAY, 100)
        settle()
        assertEquals(expected = DAY, actual = state.day)

        clock.setDateTime(date = DAY.plusDays(1), time = LocalTime.MIDNIGHT)
        minutePasses()
        assertEquals(expected = DAY.plusDays(1), actual = state.day)
        assertTrue(state.isToday)
        assertEquals(expected = TileStreak(count = 1, lit = false), actual = tile(run).streak)

        send(TodayEvent.PickDay(DAY))
        clock.setDateTime(date = DAY.plusDays(2), time = LocalTime.MIDNIGHT)
        minutePasses()
        assertEquals(expected = DAY, actual = state.day)
        assertEquals(expected = DAY.plusDays(2), actual = state.today)
    }

    /** The wait for the next minute stands still while the phone sleeps. */
    @Test
    fun `woken up on another day it shows that day at once`() = today {
        clock.setDateTime(date = DAY.plusDays(1), time = LocalTime.of(7, 0))
        settle()

        model.onEvent(TodayEvent.CameIntoView)
        settle()

        assertEquals(expected = DAY.plusDays(1), actual = state.day)
    }

    @Test
    fun `another time zone may mean another day`() = today(LocalTime.of(23, 0)) {
        habit("Run")
        assertEquals(expected = DAY, actual = state.day)

        clock.setZone(ZoneId.of("Asia/Karachi"))
        minutePasses()
        assertEquals(expected = DAY.plusDays(1), actual = state.day)

        clock.setZone(ZoneOffset.UTC)
        minutePasses()
        assertEquals(expected = DAY, actual = state.day)
    }

    @Test
    fun `browsing weeks picks nothing, and Today comes back`() = today {
        habit("Run")
        val monday = mondayOf(DAY)

        send(TodayEvent.ShowWeek(monday.minusWeeks(3)))
        assertEquals(expected = monday.minusWeeks(3), actual = state.weeks.shown)
        assertEquals(expected = DAY, actual = state.day)

        send(TodayEvent.BackToToday)
        assertEquals(expected = monday, actual = state.weeks.shown)

        send(TodayEvent.PickDay(DAY.minusDays(9)))
        assertEquals(expected = mondayOf(DAY.minusDays(9)), actual = state.weeks.shown)
        assertFalse(state.isToday)
    }

    @Test
    fun `the first day of all can be shown`() = today {
        habit("Old", start = FIRST_DAY)

        send(TodayEvent.PickDay(FIRST_DAY))

        assertEquals(expected = FIRST_DAY, actual = state.day)
        assertEquals(expected = mondayOf(FIRST_DAY), actual = state.weeks.first)
        assertEquals(expected = 1, actual = state.grid.tiles.size)
    }

    @Test
    fun `folds are kept in the store`() = today {
        val health = group("Health")
        habit("Run", look = HabitLook(group = health))
        settle()

        send(TodayEvent.FoldCompleted, TodayEvent.FoldGroup(health))
        assertTrue(snapshot().meta.todayCompletedFolded)
        assertTrue(state.grid.completedFolded)
        assertTrue(state.grid.groups.single().folded)

        send(TodayEvent.FoldCompleted, TodayEvent.FoldGroup(health))
        assertFalse(state.grid.completedFolded)
        assertFalse(state.grid.groups.single().folded)
    }

    @Test
    fun `a Tile grows and shrinks`() = today {
        val run = habit("Run")
        settle()

        send(TodayEvent.Resize(run))
        assertEquals(expected = TileSize.WIDE, actual = snapshot().habits.single().tileSize)
        assertTrue(tile(run).wide)

        send(TodayEvent.Resize(run))
        assertFalse(tile(run).wide)
    }

    @Test
    fun `arranging the day's Tiles leaves habits of other days in their places`() = today {
        val a = habit("Alpha")
        habit("Sunday only", days = WeekdayMask.of(DayOfWeek.SUNDAY))
        val b = habit("Bravo")
        val c = habit("Charlie")
        settle()

        send(TodayEvent.Arrange(listOf(c, a, b)))
        assertEquals(expected = listOf("Charlie", "Sunday only", "Alpha", "Bravo"), actual = order())

        send(TodayEvent.Step(habit = b, by = -1))
        assertEquals(expected = listOf("Charlie", "Sunday only", "Bravo", "Alpha"), actual = order())

        send(TodayEvent.Step(habit = c, by = -1))
        assertEquals(expected = listOf("Charlie", "Sunday only", "Bravo", "Alpha"), actual = order())
    }

    @Test
    fun `the menu and Edit layout open and close`() = today {
        habit("Run")

        send(TodayEvent.OpenMenu)
        assertEquals(expected = TodayMode.MENU, actual = state.mode)
        send(TodayEvent.LeaveModes, TodayEvent.EnterEditLayout)
        assertEquals(expected = TodayMode.EDITING, actual = state.mode)
        send(TodayEvent.LeaveModes)
        assertEquals(expected = TodayMode.BROWSE, actual = state.mode)
    }

    @Test
    fun `one tick works out the shown day again and no other`() = today {
        val run = habit("Run", start = DAY.minusDays(20))
        settle()
        val before = state.weeks.days
        tick(run)
        val after = state.weeks.days

        val changed = after.values.flatten().filter { day -> before.values.flatten().none { it == day } }
        assertEquals(expected = listOf(DAY), actual = changed.map { it.day })
        assertIs<TodayNotice.Celebrated>(state.notice?.notice)
    }
}
