package com.habitspen.feature.tiles.tab

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.model.HabitKind
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** What the Tiles tab shows and does (TL-01, TL-02, TL-06, TL-07, TL-08). */
class TilesViewModelTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun `one chip per habit even when it appears at several stops`() = runTest {
        editors(this) {
            habit("Run", routines = listOf(routine("Morning", LocalTime.MIN), routine("Evening", LocalTime.NOON)))
            val stops = tilesModel().state.value.timeline
            assertEquals(expected = 2, actual = stops.size)
            assertSame(expected = stops.first().chips.single(), actual = stops.last().chips.single())
        }
    }

    @Test
    fun `counts the active habits and Routines, and the archived one stays apart`() = runTest {
        editors(this) {
            val morning = routine("Morning", LocalTime.of(7, 0))
            habit("Run", routines = listOf(morning))
            val old = habit("Old")
            store.habits.archive(old, DAY)
            val model = tilesModel()

            val state = model.state.value
            assertEquals(expected = 1, actual = state.activeCount)
            assertEquals(expected = listOf("Run"), actual = state.parts.single().rows.map { it.look.name })
            assertEquals(expected = listOf("Morning"), actual = state.parts.single().rows.single().routineNames)
            assertEquals(expected = listOf("Old"), actual = state.archived.map { it.name })
            assertEquals(expected = 1, actual = state.routines.single().habitCount)
            assertTrue(!state.canReorder)
        }
    }

    @Test
    fun `the segment is kept when the screen is made again`() = runTest {
        editors(this) {
            val saved = SavedStateHandle()
            val model = tilesModel(saved)
            send(model, TilesEvent.Show(TilesSegment.ROUTINES))

            assertEquals(expected = TilesSegment.ROUTINES, actual = tilesModel(saved).state.value.segment)
        }
    }

    @Test
    fun `ticking on the timeline writes the day, and Undo brings back a note`() = runTest {
        editors(this) {
            val morning = routine("Morning", LocalTime.of(7, 0))
            val run = habit("Run", routines = listOf(morning))
            val read = habit("Read", routines = listOf(morning))
            store.logEntry(read, DAY, 100, "Chapter 4")
            val model = tilesModel()

            send(model, TilesEvent.Tick(run))
            assertEquals(expected = 100, actual = snapshot().logs[run]?.valueOn(DAY))
            assertTrue(model.state.value.timeline.single().done)
            assertNull(model.state.value.notice)

            send(model, TilesEvent.Tick(read))
            val told = assertIs<TilesNotice.Cleared>(model.state.value.notice?.notice)
            assertEquals(expected = "Read", actual = told.name)
            assertNull(snapshot().logs[read]?.valueOn(DAY))

            send(model, TilesEvent.UndoClear)
            assertEquals(expected = 100, actual = snapshot().logs[read]?.valueOn(DAY))
            assertEquals(expected = "Chapter 4", actual = store.entryNote(read, DAY))
        }
    }

    @Test
    fun `taking back a tick without a note says nothing`() = runTest {
        editors(this) {
            val morning = routine("Morning", LocalTime.of(7, 0))
            val water = habit("Water", HabitKind.PERCENT, routines = listOf(morning))
            val model = tilesModel()

            send(model, TilesEvent.Tick(water), TilesEvent.Tick(water))

            assertNull(model.state.value.notice)
            assertNull(snapshot().logs[water]?.valueOn(DAY))
        }
    }

    @Test
    fun `restoring an archived habit says so, and a shown notice goes`() = runTest {
        editors(this) {
            val old = habit("Old")
            store.habits.archive(old, DAY)
            val model = tilesModel()

            send(model, TilesEvent.Restore(old))

            val noticed = checkNotNull(model.state.value.notice)
            assertEquals(expected = TilesNotice.Restored("Old"), actual = noticed.notice)
            assertEquals(expected = 1, actual = model.state.value.activeCount)
            send(model, TilesEvent.NoticeShown(noticed.id))
            assertNull(model.state.value.notice)
        }
    }

    @Test
    fun `Routines done today are marked, and the timeline says when the next one starts`() = runTest {
        editors(this) {
            val morning = routine("Morning", LocalTime.of(7, 0))
            val evening = routine("Evening", LocalTime.of(21, 0))
            val run = habit("Run", routines = listOf(morning))
            habit("Read", routines = listOf(evening))
            store.logEntry(run, DAY, 100)
            val model = tilesModel()

            val state = model.state.value
            assertEquals(expected = listOf(true, false), actual = state.routines.map { it.doneToday })
            assertEquals(expected = StopStatus.Done, actual = state.timeline[0].status)
            assertEquals(expected = StopStatus.StartsIn(9 * 60), actual = state.timeline[1].status)
        }
    }

    /** The wait for the next minute stands still while the phone sleeps. */
    @Test
    fun `woken up later the timeline is right at once`() = runTest {
        editors(this) {
            habit("Run", routines = listOf(routine("Evening", LocalTime.of(21, 0))))
            val model = tilesModel()
            assertEquals(expected = StopStatus.StartsIn(9 * 60), actual = model.state.value.timeline.single().status)

            clock.setDateTime(date = DAY, time = LocalTime.of(20, 0))
            model.onEvent(TilesEvent.CameIntoView)
            settle()

            assertEquals(expected = StopStatus.StartsIn(60), actual = model.state.value.timeline.single().status)
        }
    }

    @Test
    fun `two quick taps on a chip tick it and take it back`() = runTest {
        editors(this, slowWrites = true) {
            val run = habit("Run", routines = listOf(routine("Morning", LocalTime.of(7, 0))))
            val model = tilesModel()

            model.onEvent(TilesEvent.Tick(run))
            model.onEvent(TilesEvent.Tick(run))
            settle()

            assertNull(snapshot().logs[run]?.valueOn(DAY))
        }
    }
}
