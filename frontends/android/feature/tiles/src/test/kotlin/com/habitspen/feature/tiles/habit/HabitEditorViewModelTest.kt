package com.habitspen.feature.tiles.habit

import androidx.lifecycle.SavedStateHandle
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.feature.tiles.editors
import com.habitspen.feature.tiles.navigation.EditorOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The habit editor's rules (E-01 to E-09): what can be saved, what closing asks, what is written. */
class HabitEditorViewModelTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a new habit can be saved once it has a name and a day, and is saved wide`() = runTest {
        editors(this) {
            val model = HabitEditorViewModel(store, clock, null, SavedStateHandle())
            collect(model.state)

            assertTrue(model.state.value.ready)
            assertFalse(model.state.value.canSave)
            model.onEvent(HabitEditorEvent.Edit { copy(name = "  Stretch  ") })
            settle()
            assertTrue(model.state.value.canSave)
            model.onEvent(HabitEditorEvent.Edit { copy(weekdays = WeekdayMask.NONE.bits) })
            settle()
            assertFalse(model.state.value.canSave)
            model.onEvent(HabitEditorEvent.Edit { copy(weekdays = WeekdayMask.EVERY_DAY.bits, newGroup = "Health") })
            model.onEvent(HabitEditorEvent.Save)
            settle()

            assertEquals(EditorOutcome.HabitAdded("Stretch"), model.state.value.outcome)
            val habit = snapshot().habits.single()
            assertEquals("Stretch", habit.name)
            assertEquals(TileSize.WIDE, habit.tileSize)
            assertEquals("Health", snapshot().groups.single().name)
            assertEquals(snapshot().groups.single().id, habit.groupId)
        }
    }

    @Test
    fun `closing asks only when something would be lost`() = runTest {
        editors(this) {
            val id = addHabit("Read")
            val model = HabitEditorViewModel(store, clock, id, SavedStateHandle())
            collect(model.state)

            model.onEvent(HabitEditorEvent.Edit { copy(name = "Read ") })
            settle()
            assertFalse(model.state.value.dirty)
            model.onEvent(HabitEditorEvent.Edit { copy(name = "Read more") })
            model.onEvent(HabitEditorEvent.Close)
            settle()
            assertEquals(HabitOverlay.DISCARD, model.state.value.overlay)
            assertNull(model.state.value.outcome)

            model.onEvent(HabitEditorEvent.Close)
            settle()
            assertEquals(HabitOverlay.NONE, model.state.value.overlay)
            model.onEvent(HabitEditorEvent.Discard)
            settle()
            assertEquals(EditorOutcome.Closed, model.state.value.outcome)
            assertEquals("Read", snapshot().habits.single().name)
        }
    }

    @Test
    fun `the type of a saved habit stays, and archive and delete report themselves`() = runTest {
        editors(this) {
            val id = addHabit("Read", HabitKind.PERCENT)
            val model = HabitEditorViewModel(store, clock, id, SavedStateHandle())
            collect(model.state)

            assertFalse(model.state.value.isNew)
            assertEquals(HabitKind.PERCENT, model.state.value.draft.kind)
            model.onEvent(HabitEditorEvent.Archive)
            settle()
            assertEquals(EditorOutcome.HabitArchived(habit = id, name = "Read"), model.state.value.outcome)
            assertTrue(snapshot().habits.single().isArchived)

            val again = HabitEditorViewModel(store, clock, id, SavedStateHandle())
            collect(again.state)
            again.onEvent(HabitEditorEvent.AskDelete)
            settle()
            assertEquals(HabitOverlay.DELETE, again.state.value.overlay)
            again.onEvent(HabitEditorEvent.Delete)
            settle()
            assertEquals(EditorOutcome.HabitDeleted("Read"), again.state.value.outcome)
            assertTrue(snapshot().habits.isEmpty())
        }
    }

    @Test
    fun `a form survives the app being put away`() = runTest {
        editors(this) {
            val saved = SavedStateHandle()
            val first = HabitEditorViewModel(store, clock, null, saved)
            collect(first.state)
            first.onEvent(HabitEditorEvent.Edit { copy(name = "Half typed", reminder = true) })
            settle()

            val second = HabitEditorViewModel(store, clock, null, saved)
            collect(second.state)

            assertEquals("Half typed", second.state.value.draft.name)
            assertTrue(second.state.value.draft.reminder)
            assertTrue(second.state.value.dirty)
        }
    }

    @Test
    fun `an editor for a habit that is gone closes`() = runTest {
        editors(this) {
            val model = HabitEditorViewModel(store, clock, HabitId("gone"), SavedStateHandle())
            collect(model.state)

            assertEquals(EditorOutcome.Closed, model.state.value.outcome)
        }
    }

    @Test
    fun `a second tap on Add while the sheet slides out adds nothing`() = runTest {
        editors(this) {
            val model = HabitEditorViewModel(store, clock, null, SavedStateHandle())
            collect(model.state)
            model.onEvent(HabitEditorEvent.Edit { copy(name = "Stretch") })
            model.onEvent(HabitEditorEvent.Save)
            settle()
            model.onEvent(HabitEditorEvent.OutcomeHandled)
            settle()

            assertFalse(model.state.value.canSave)
            model.onEvent(HabitEditorEvent.Save)
            settle()
            assertEquals(listOf("Stretch"), snapshot().habits.map { it.name })
        }
    }
}
