package com.habitspen.feature.tiles.routine

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.WeekdayMask
import com.habitspen.feature.tiles.editors
import com.habitspen.feature.tiles.navigation.EditorOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import java.time.LocalTime
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The Routine editor's rules (E-10 to E-18). */
class RoutineEditorViewModelTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a new Routine starts at 7 PM every day and takes the picked habits`() = runTest {
        editors(this) {
            val habit = addHabit("Read")
            val model = RoutineEditorViewModel(store, null, SavedStateHandle())
            collect(model.state)

            assertFalse(model.state.value.canSave)
            model.onEvent(RoutineEditorEvent.Edit { copy(name = "Evening", habitIds = listOf(habit.value)) })
            model.onEvent(RoutineEditorEvent.Save)
            settle()

            assertEquals(EditorOutcome.RoutineAdded("Evening"), model.state.value.outcome)
            val routine = snapshot().routines.single()
            assertEquals(LocalTime.of(19, 0), routine.time?.start)
            assertNull(routine.time?.end)
            assertEquals(WeekdayMask.EVERY_DAY, routine.ringDays)
            assertEquals(RoutineSound.CHIME, routine.sound)
            assertEquals(RoutineVibration.PULSE, routine.vibration)
            assertEquals(listOf(routine.id), snapshot().habits.single().routineIds)
        }
    }

    @Test
    fun `without a time the days, sound and vibration stay as they were saved`() = runTest {
        editors(this) {
            val created = RoutineEditorViewModel(store, null, SavedStateHandle())
            collect(created.state)
            created.onEvent(
                RoutineEditorEvent.Edit {
                    copy(name = "Morning", weekdays = WeekdayMask.WEEKDAYS.bits, sound = RoutineSound.MARIMBA)
                },
            )
            created.onEvent(RoutineEditorEvent.Save)
            settle()
            val id = snapshot().routines.single().id

            val model = RoutineEditorViewModel(store, id, SavedStateHandle())
            collect(model.state)
            model.onEvent(RoutineEditorEvent.Edit { withTime(false) })
            model.onEvent(RoutineEditorEvent.Save)
            settle()

            val routine = snapshot().routines.single()
            assertNull(routine.time)
            assertEquals(WeekdayMask.WEEKDAYS, routine.ringDays)
            assertEquals(RoutineSound.MARIMBA, routine.sound)
        }
    }

    @Test
    fun `switching the end time on puts it an hour after the start, past midnight too`() {
        val late = RoutineDraft(startMinute = 23 * 60 + 30, endMinute = 23 * 60 + 30)

        assertEquals(30, late.withEnd(true).endMinute)
        assertTrue(late.withEnd(true).hasEnd)
        assertFalse(late.withEnd(true).withTime(false).hasEnd)
    }

    @Test
    fun `closing asks after a change and delete reports itself`() = runTest {
        editors(this) {
            val created = RoutineEditorViewModel(store, null, SavedStateHandle())
            collect(created.state)
            created.onEvent(RoutineEditorEvent.Edit { copy(name = "Break") })
            created.onEvent(RoutineEditorEvent.Save)
            settle()
            val model = RoutineEditorViewModel(store, snapshot().routines.single().id, SavedStateHandle())
            collect(model.state)

            assertFalse(model.state.value.dirty)
            model.onEvent(RoutineEditorEvent.Edit { copy(sound = RoutineSound.SILENT) })
            model.onEvent(RoutineEditorEvent.Close)
            settle()
            assertEquals(RoutineOverlay.DISCARD, model.state.value.overlay)
            model.onEvent(RoutineEditorEvent.CloseOverlay)
            model.onEvent(RoutineEditorEvent.AskDelete)
            model.onEvent(RoutineEditorEvent.Delete)
            settle()

            assertEquals(EditorOutcome.RoutineDeleted("Break"), model.state.value.outcome)
            assertTrue(snapshot().routines.isEmpty())
        }
    }

    @Test
    fun `a second tap on Add while the sheet slides out adds nothing`() = runTest {
        editors(this) {
            val model = RoutineEditorViewModel(store, null, SavedStateHandle())
            collect(model.state)
            model.onEvent(RoutineEditorEvent.Edit { copy(name = "Evening") })
            model.onEvent(RoutineEditorEvent.Save)
            settle()
            model.onEvent(RoutineEditorEvent.OutcomeHandled)
            settle()

            assertFalse(model.state.value.canSave)
            model.onEvent(RoutineEditorEvent.Save)
            settle()
            assertEquals(listOf("Evening"), snapshot().routines.map { it.name })
        }
    }
}
