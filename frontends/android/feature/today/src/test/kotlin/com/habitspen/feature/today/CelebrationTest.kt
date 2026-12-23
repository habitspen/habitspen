package com.habitspen.feature.today

import com.habitspen.core.model.HabitKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** T-12: once each time the last habit of today is finished, and never otherwise. */
class CelebrationTest {

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private val TodayBench.bursts: Int get() = state.score.celebration

    @Test
    fun `the last habit of the day sets it off, the others don't`() = today {
        val run = habit("Run", start = DAY)
        val read = habit("Read", HabitKind.PERCENT, start = DAY)
        settle()
        assertNull(state.lastLeft)

        tick(run)
        assertEquals(expected = 0, actual = bursts)
        assertEquals(expected = read, actual = state.lastLeft)

        send(TodayEvent.SetValue(read, value = 95, celebrate = true))
        assertEquals(expected = 0, actual = bursts)

        send(TodayEvent.SetValue(read, value = 100, celebrate = true))
        assertEquals(expected = 1, actual = bursts)
        assertTrue(state.score.perfect)
        assertEquals(expected = TodayNotice.Celebrated(streak = 1), actual = state.notice?.notice)
    }

    @Test
    fun `taking a tick back and giving it again counts again`() = today {
        val run = habit("Run", start = DAY)

        tick(run)
        tick(run)
        assertEquals(expected = 1, actual = bursts)
        tick(run)
        assertEquals(expected = 2, actual = bursts)
    }

    @Test
    fun `saving 100 once more is not another one`() = today {
        val read = habit("Read", HabitKind.PERCENT, start = DAY)

        send(TodayEvent.SetValue(read, value = 100, celebrate = true))
        send(TodayEvent.SetValue(read, value = 100, celebrate = true))

        assertEquals(expected = 1, actual = bursts)
    }

    @Test
    fun `it stays calm when Celebrations are off or movement is reduced`() = today {
        val run = habit("Run", start = DAY)

        tick(run, celebrate = false)

        assertTrue(state.score.perfect)
        assertEquals(expected = 0, actual = bursts)
        assertNull(state.notice)
    }

    @Test
    fun `a past day is finished quietly`() = today {
        val run = habit("Run", start = DAY.minusDays(1))
        send(TodayEvent.PickDay(DAY.minusDays(1)))

        tick(run)

        assertTrue(state.score.perfect)
        assertEquals(expected = 0, actual = bursts)
        assertNull(state.notice)
    }

    @Test
    fun `the words count the perfect days up to today`() = today {
        val run = habit("Run", start = DAY.minusDays(5))
        for (back in 1L..4L) store.logEntry(run, DAY.minusDays(back), 100)
        settle()

        tick(run)

        assertEquals(expected = TodayNotice.Celebrated(streak = 5), actual = state.notice?.notice)
        assertEquals(expected = 5, actual = state.score.streak)
    }

    @Test
    fun `the next day starts without a burst`() = today(LocalTime.of(23, 59)) {
        val run = habit("Run", start = DAY)
        tick(run)
        assertEquals(expected = 1, actual = bursts)

        clock.setDateTime(date = DAY.plusDays(1), time = LocalTime.MIDNIGHT)
        minutePasses()

        assertEquals(expected = 0, actual = bursts)
    }
}
