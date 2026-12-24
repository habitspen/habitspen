package com.habitspen.feature.today

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.LocalTime
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Taps that come faster than the phone writes: each one counts from what the one before it did. */
class TodayQuickTapsTest {

    @BeforeEach
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterEach
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun tick(bench: TodayBench, vararg names: String) {
        for (name in names) {
            val id = bench.state.grid.tiles.single { it.tile.name == name }.id
            bench.model.onEvent(TodayEvent.Tick(habit = id, celebrate = true))
        }
        bench.settle()
    }

    @Test
    fun `two quick taps on one Tile tick it and take it back`() = today(slowWrites = true) {
        val run = habit("Run")
        settle()

        tick(this, "Run", "Run")

        assertNull(valueOn(run, DAY))
    }

    @Test
    fun `the last two Tiles ticked at once still celebrate the day`() = today(slowWrites = true) {
        habit("Run")
        habit("Read")
        settle()

        tick(this, "Run", "Read")

        assertIs<TodayNotice.Celebrated>(state.notice?.notice)
    }

    @Test
    fun `two quick taps on Completed leave it as it was`() = today(slowWrites = true) {
        habit("Run")
        settle()

        model.onEvent(TodayEvent.FoldCompleted)
        model.onEvent(TodayEvent.FoldCompleted)
        settle()

        assertFalse(snapshot().meta.todayCompletedFolded)
    }

    @Test
    fun `a tick at 23h59m59s that is written after midnight belongs to the day it was tapped on`() =
        today(time = LocalTime.of(23, 59, 59), slowWrites = true) {
            val run = habit("Run")
            settle()

            model.onEvent(TodayEvent.Tick(habit = run, celebrate = true))
            clock.setDateTime(date = DAY.plusDays(1), time = LocalTime.MIDNIGHT)
            settle()

            assertEquals(expected = 100, actual = valueOn(run, DAY))
            assertNull(valueOn(run, DAY.plusDays(1)))
        }
}
