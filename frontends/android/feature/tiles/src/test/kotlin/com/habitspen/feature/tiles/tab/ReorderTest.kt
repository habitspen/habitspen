package com.habitspen.feature.tiles.tab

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

private const val ROW = 60
private const val SPACING = 8f

/** Reorder mode (TL-03), ported from `groups_ui_test.dart`, with the drag's own arithmetic. */
class ReorderTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun lines(state: TilesUiState): List<String> = state.reorder.map { row ->
        when (row) {
            is ReorderRow.Heading -> "#" + row.group.name
            is ReorderRow.Item -> row.look.name
        }
    }

    @Test
    fun `group headings step with their arrows, and a habit moved past one joins it`() = runTest {
        editors(this) {
            val loose = habit("Loose")
            val apple = habit("Apple")
            val berry = habit("Berry")
            store.groups.add("Ants", setOf(apple))
            store.groups.add("Bees", setOf(berry))
            val model = tilesModel()
            val (ants, bees) = snapshot().groups.map { it.id }
            send(model, TilesEvent.ToggleReorder)

            send(model, TilesEvent.StepGroup(bees, -1))
            assertEquals(expected = listOf("Bees", "Ants"), actual = snapshot().groups.map { it.name })
            assertEquals(
                expected = listOf("Loose", "#Bees", "Berry", "#Ants", "Apple"),
                actual = lines(model.state.value),
            )

            send(model, TilesEvent.StepHabit(apple, -1))
            assertEquals(expected = bees, actual = snapshot().habits.single { it.id == apple }.groupId)

            send(model, TilesEvent.StepHabit(loose, 1))
            assertEquals(
                expected = listOf("#Bees", "Loose", "Berry", "Apple", "#Ants"),
                actual = lines(model.state.value),
            )
            assertEquals(expected = listOf(bees, ants), actual = snapshot().groups.map { it.id })
        }
    }

    @Test
    fun `a dragged row lands past every middle it crossed`() = runTest {
        editors(this) {
            habit("A")
            habit("B")
            habit("C")
            val rows = tilesModel().state.value.reorder
            val drag = RowDrag()
            rows.forEach { drag.measured(it.key, ROW) }

            drag.start(rows[0].key)
            drag.pull(20f)
            assertEquals(expected = 0, actual = drag.target(rows, SPACING))
            drag.pull(30f)
            assertEquals(expected = 1, actual = drag.target(rows, SPACING))
            assertEquals(expected = -(ROW + SPACING), actual = drag.stepAside(rows, index = 1, to = 1, SPACING))
            drag.pull(500f)
            assertEquals(expected = 2, actual = drag.target(rows, SPACING))
            drag.pull(-1000f)
            assertEquals(expected = 0, actual = drag.target(rows, SPACING))
        }
    }

    @Test
    fun `a dragged heading folds its habits under it and takes them along`() = runTest {
        editors(this) {
            habit("Loose")
            val apple = habit("Apple")
            val berry = habit("Berry")
            store.groups.add("Ants", setOf(apple))
            store.groups.add("Bees", setOf(berry))
            val rows = tilesModel().state.value.reorder
            val bees = rows.single { it is ReorderRow.Heading && it.group.name == "Bees" }

            val folded = visibleRows(rows, bees.key)
            assertEquals(expected = rows.size - 1, actual = folded.size)

            val moved = movedRows(rows, from = rows.indexOf(bees), to = 1)
            val names = moved.map { if (it is ReorderRow.Item) it.look.name else "#" }
            assertEquals(expected = listOf("Loose", "#", "Berry", "#", "Apple"), actual = names)
        }
    }

    @Test
    fun `two quick taps on an arrow move the same habit twice`() = runTest {
        editors(this, slowWrites = true) {
            val first = habit("A")
            habit("B")
            habit("C")
            val model = tilesModel()

            model.onEvent(TilesEvent.StepHabit(first, 1))
            model.onEvent(TilesEvent.StepHabit(first, 1))
            settle()

            assertEquals(expected = listOf("B", "C", "A"), actual = lines(model.state.value))
        }
    }

    @Test
    fun `a dropped row is the one that was dragged, wherever an earlier move has put it`() = runTest {
        editors(this, slowWrites = true) {
            val first = habit("A")
            val last = habit("B")
            habit("C")
            val model = tilesModel()

            model.onEvent(TilesEvent.StepHabit(last, -1))
            model.onEvent(TilesEvent.DropRow(key = habitKey(first), to = 2))
            settle()

            assertEquals(expected = listOf("B", "C", "A"), actual = lines(model.state.value))
        }
    }
}
