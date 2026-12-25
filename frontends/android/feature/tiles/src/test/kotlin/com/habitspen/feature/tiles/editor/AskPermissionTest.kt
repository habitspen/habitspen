package com.habitspen.feature.tiles.editor

import android.app.NotificationManager
import android.content.Context
import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.model.WeekdayMask
import com.habitspen.feature.tiles.Editors
import com.habitspen.feature.tiles.editors
import com.habitspen.feature.tiles.habit.HabitEditorEvent
import com.habitspen.feature.tiles.habit.HabitEditorViewModel
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.routine.RoutineEditorEvent
import com.habitspen.feature.tiles.routine.RoutineEditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** When an editor asks about notifications, and that it closes whatever the answer is (stage-d-reminders.md §5.1). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class AskPermissionTest {

    @Before
    public fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        allowNotifications(false)
    }

    @After
    public fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun allowNotifications(allowed: Boolean) {
        val context: Context = RuntimeEnvironment.getApplication()
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(allowed)
    }

    private fun Editors.save(model: HabitEditorViewModel) {
        model.onEvent(HabitEditorEvent.Save)
        settle()
    }

    private fun Editors.save(model: RoutineEditorViewModel) {
        model.onEvent(RoutineEditorEvent.Save)
        settle()
    }

    @Test
    public fun `a new habit with a reminder is saved, asks, and closes after a no`() = runTest {
        editors(this) {
            val model = habitEditor()
            model.onEvent(HabitEditorEvent.Edit { copy(name = "Read", reminder = true) })
            save(model)

            assertEquals(listOf("Read"), snapshot().habits.map { it.name })
            assertEquals(PermissionStep.WANTED, model.state.value.permission)
            assertNull(model.state.value.outcome)
            assertFalse(model.state.value.canSave)

            model.onEvent(HabitEditorEvent.PermissionShown)
            settle()
            assertEquals(PermissionStep.SHOWN, model.state.value.permission)

            model.onEvent(HabitEditorEvent.PermissionAnswered(allowed = false))
            settle()
            assertEquals(EditorOutcome.HabitAdded("Read"), model.state.value.outcome)
            assertNull(model.state.value.permission)
            assertTrue(reminders.wasDenied)
        }
    }

    @Test
    public fun `it asks once, and not at all when nothing rings or notifications are on`() = runTest {
        editors(this) {
            val quiet = habitEditor()
            quiet.onEvent(HabitEditorEvent.Edit { copy(name = "Quiet") })
            save(quiet)
            assertEquals(EditorOutcome.HabitAdded("Quiet"), quiet.state.value.outcome)

            allowNotifications(true)
            val allowed = habitEditor()
            allowed.onEvent(HabitEditorEvent.Edit { copy(name = "Allowed", reminder = true) })
            save(allowed)
            assertEquals(EditorOutcome.HabitAdded("Allowed"), allowed.state.value.outcome)

            allowNotifications(false)
            repeat(2) { round ->
                val model = habitEditor()
                model.onEvent(HabitEditorEvent.Edit { copy(name = "Rings", reminder = true) })
                save(model)
                assertEquals(round == 0, model.state.value.permission != null)
            }
        }
    }

    @Test
    public fun `a changed habit asks for a new reminder time, not for a moved one`() = runTest {
        editors(this) {
            val id = addHabit("Read")
            allowNotifications(true)
            val first = habitEditor(id)
            first.onEvent(HabitEditorEvent.Edit { copy(reminder = true) })
            save(first)

            allowNotifications(false)
            val moved = habitEditor(id)
            moved.onEvent(HabitEditorEvent.Edit { copy(reminderMinute = reminderMinute + 5) })
            save(moved)
            assertEquals(EditorOutcome.HabitSaved, moved.state.value.outcome)

            val off = habitEditor(id)
            off.onEvent(HabitEditorEvent.Edit { copy(reminder = false) })
            save(off)
            val on = habitEditor(id)
            on.onEvent(HabitEditorEvent.Edit { copy(reminder = true) })
            save(on)
            assertEquals(PermissionStep.WANTED, on.state.value.permission)
        }
    }

    @Test
    public fun `joining a Routine that rings asks, one without days doesn't`() = runTest {
        editors(this) {
            val id = addHabit("Read")
            for (days in listOf(WeekdayMask.NONE, WeekdayMask.EVERY_DAY)) {
                val routine = routineEditor()
                routine.onEvent(RoutineEditorEvent.Edit { copy(name = "R${days.bits}", weekdays = days.bits) })
                save(routine)
                // Nobody is in it yet.
                assertNull(routine.state.value.permission)
            }
            val (silent, ringing) = listOf(
                "R0",
                "R127",
            ).map { name -> snapshot().routines.single { it.name == name }.id }

            val first = habitEditor(id)
            first.onEvent(HabitEditorEvent.Edit { copy(routineIds = listOf(silent.value)) })
            save(first)
            assertEquals(EditorOutcome.HabitSaved, first.state.value.outcome)

            val second = habitEditor(id)
            second.onEvent(HabitEditorEvent.Edit { copy(routineIds = listOf(silent.value, ringing.value)) })
            save(second)
            assertEquals(PermissionStep.WANTED, second.state.value.permission)
        }
    }

    @Test
    public fun `a Routine asks once it has a time, a day and a habit`() = runTest {
        editors(this) {
            val habit = addHabit("Read")
            val empty = routineEditor()
            empty.onEvent(RoutineEditorEvent.Edit { copy(name = "Evening") })
            save(empty)
            assertEquals(EditorOutcome.RoutineAdded("Evening"), empty.state.value.outcome)
            val id = snapshot().routines.single().id

            val renamed = routineEditor(id)
            renamed.onEvent(RoutineEditorEvent.Edit { copy(name = "Night") })
            save(renamed)
            assertEquals(EditorOutcome.RoutineSaved, renamed.state.value.outcome)

            val filled = routineEditor(id)
            filled.onEvent(RoutineEditorEvent.Edit { copy(habitIds = listOf(habit.value)) })
            save(filled)
            assertEquals(PermissionStep.WANTED, filled.state.value.permission)
            filled.onEvent(RoutineEditorEvent.PermissionAnswered(allowed = true))
            settle()
            assertEquals(EditorOutcome.RoutineSaved, filled.state.value.outcome)
            assertFalse(reminders.wasDenied)
        }
    }

    @Test
    public fun `a Routine that rang before doesn't ask when it changes`() = runTest {
        editors(this) {
            val habit = addHabit("Read")
            allowNotifications(true)
            val new = routineEditor()
            new.onEvent(RoutineEditorEvent.Edit { copy(name = "Evening", habitIds = listOf(habit.value)) })
            save(new)

            allowNotifications(false)
            val changed = routineEditor(snapshot().routines.single().id)
            changed.onEvent(RoutineEditorEvent.Edit { copy(startMinute = 60) })
            save(changed)
            assertEquals(EditorOutcome.RoutineSaved, changed.state.value.outcome)
        }
    }

    @Test
    public fun `closed by Android during the question, it doesn't save a second time`() = runTest {
        editors(this) {
            val saved = SavedStateHandle()
            val model = habitEditor(saved = saved)
            model.onEvent(HabitEditorEvent.Edit { copy(name = "Read", reminder = true) })
            save(model)

            val again = habitEditor(saved = saved)
            assertEquals(EditorOutcome.Closed, again.state.value.outcome)
            save(again)
            assertEquals(1, snapshot().habits.size)
        }
    }
}
