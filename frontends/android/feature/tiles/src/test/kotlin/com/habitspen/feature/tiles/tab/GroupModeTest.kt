package com.habitspen.feature.tiles.tab

import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Group mode (TL-04), ported from `groups_ui_test.dart`. */
class GroupModeTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    fun `select habits, make a group with them, rename it, delete it`() = runTest {
        editors(this) {
            val read = habit("Read")
            val run = habit("Run")
            habit("Water")
            val model = tilesModel()

            send(model, TilesEvent.ToggleGrouping, TilesEvent.Select(read), TilesEvent.Select(run))
            assertEquals(expected = setOf(read, run), actual = model.state.value.selected)

            send(model, TilesEvent.AskMove)
            assertEquals(expected = TilesSheet.MoveTo(2, emptyList()), actual = model.state.value.sheet)
            send(model, TilesEvent.AskNewGroup)
            assertIs<TilesSheet.NewGroup>(model.state.value.sheet)
            send(model, TilesEvent.CreateGroup("Health"))

            var state = model.state.value
            assertNull(state.sheet)
            assertEquals(expected = TilesNotice.Moved(2, "Health"), actual = state.notice?.notice)
            assertEquals(expected = TilesMode.GROUPING, actual = state.mode)
            assertTrue(state.selected.isEmpty())
            assertEquals(expected = listOf(null, "Health"), actual = state.parts.map { it.group?.name })
            assertEquals(expected = listOf("Water"), actual = state.parts[0].rows.map { it.look.name })
            assertEquals(expected = listOf("Read", "Run"), actual = state.parts[1].rows.map { it.look.name })

            val health = snapshot().groups.single().id
            send(model, TilesEvent.EditGroup(health))
            assertEquals(expected = 2, actual = assertIs<TilesSheet.EditGroup>(model.state.value.sheet).habitCount)
            send(model, TilesEvent.RenameGroup("Body"))
            assertEquals(expected = "Body", actual = snapshot().groups.single().name)

            send(model, TilesEvent.EditGroup(health), TilesEvent.AskDeleteGroup)
            assertTrue(assertIs<TilesSheet.EditGroup>(model.state.value.sheet).confirmDelete)
            send(model, TilesEvent.KeepGroup)
            assertTrue(!assertIs<TilesSheet.EditGroup>(model.state.value.sheet).confirmDelete)
            send(model, TilesEvent.AskDeleteGroup, TilesEvent.DeleteGroup)

            state = model.state.value
            assertNull(state.sheet)
            assertEquals(expected = TilesNotice.GroupDeleted("Body"), actual = state.notice?.notice)
            assertTrue(snapshot().groups.isEmpty())
            assertEquals(expected = 3, actual = snapshot().habits.count { it.groupId == null })

            send(model, TilesEvent.ToggleGrouping)
            assertEquals(expected = TilesMode.BROWSE, actual = model.state.value.mode)
        }
    }

    @Test
    fun `a second tap on a Group sheet that is sliding away does nothing`() = runTest {
        editors(this, slowWrites = true) {
            val read = habit("Read")
            val model = tilesModel()

            send(model, TilesEvent.ToggleGrouping, TilesEvent.Select(read), TilesEvent.AskNewGroup)
            model.onEvent(TilesEvent.CreateGroup("Health"))
            model.onEvent(TilesEvent.CreateGroup("Health"))
            settle()
            assertEquals(expected = TilesNotice.Moved(1, "Health"), actual = model.state.value.notice?.notice)

            send(model, TilesEvent.Select(read), TilesEvent.AskMove)
            model.onEvent(TilesEvent.MoveTo(null))
            model.onEvent(TilesEvent.MoveTo(snapshot().groups.single().id))
            settle()
            assertNull(snapshot().habits.single().groupId)
        }
    }

    @Test
    fun `a heading folds its group on Tiles only, and moving into it opens it`() = runTest {
        editors(this) {
            val read = habit("Read")
            val tmp = habit("Tmp")
            store.groups.add("Health", setOf(read))
            store.groups.add("Later")
            val model = tilesModel()
            val (health, later) = snapshot().groups.map { it.id }

            assertEquals(expected = 0, actual = model.state.value.parts.single { it.group?.id == later }.rows.size)

            send(model, TilesEvent.Fold(health))
            assertTrue(model.state.value.parts.single { it.group?.id == health }.folded)
            assertEquals(expected = setOf(health), actual = snapshot().meta.tilesFoldedGroups)
            assertTrue(snapshot().meta.todayFoldedGroups.isEmpty())

            send(model, TilesEvent.ToggleGrouping, TilesEvent.Select(tmp))
            send(model, TilesEvent.AskMove, TilesEvent.MoveTo(health))
            assertEquals(expected = TilesNotice.Moved(1, "Health"), actual = model.state.value.notice?.notice)
            assertTrue(snapshot().meta.tilesFoldedGroups.isEmpty())

            send(model, TilesEvent.Select(read), TilesEvent.AskMove, TilesEvent.MoveTo(null))
            assertEquals(expected = TilesNotice.Moved(1, null), actual = model.state.value.notice?.notice)
        }
    }

    @Test
    fun `a name another group has is refused`() = runTest {
        editors(this) {
            val read = habit("Read")
            store.groups.add("Health")
            val model = tilesModel()

            send(model, TilesEvent.ToggleGrouping, TilesEvent.Select(read), TilesEvent.AskNewGroup)
            send(model, TilesEvent.CreateGroup("health"))

            assertIs<WriteProblem>(assertIs<TilesNotice.Refused>(model.state.value.notice?.notice).problem)
            assertEquals(expected = 1, actual = snapshot().groups.size)
        }
    }

    @Test
    fun `leaving the tab or opening Routines ends the mode`() = runTest {
        editors(this) {
            val read = habit("Read")
            habit("Run")
            val model = tilesModel()

            send(model, TilesEvent.ToggleGrouping, TilesEvent.Select(read), TilesEvent.LeaveModes)
            assertEquals(expected = TilesMode.BROWSE, actual = model.state.value.mode)
            assertTrue(model.state.value.selected.isEmpty())

            send(model, TilesEvent.ToggleReorder, TilesEvent.Show(TilesSegment.ROUTINES))
            assertEquals(expected = TilesMode.BROWSE, actual = model.state.value.mode)
        }
    }
}
