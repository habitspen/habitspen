package com.habitspen.feature.today.grid

import androidx.compose.ui.geometry.Rect
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.DAY
import com.habitspen.feature.today.TodayTile
import com.habitspen.feature.today.TodayTiles
import com.habitspen.feature.today.tileOf
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** T-09: how the grid gets from one arrangement to the next. */
class GridMoverTest {

    private val mover = GridMover()

    private fun ask(
        vararg tiles: TodayTile,
        folded: Boolean = false,
        motion: MotionLevel = MotionLevel.FULL,
        isEditing: Boolean = false,
        daysLater: Long = 0,
    ) = mover.next(
        GridRequest(
            day = DAY.plusDays(daysLater),
            grid = TodayTiles(tiles = tiles.toList(), completedFolded = folded),
            isFuture = false,
            isEditing = isEditing,
            motion = HpMotion(motion),
        ),
    )

    private val run = tileOf("Run")
    private val ran = tileOf("Run", value = 100)
    private val read = tileOf("Read")

    @Test
    fun `the first look is simply there`() {
        val shown = ask(run, read)

        assertEquals(expected = GridMove.NONE, actual = shown.scene.move)
        assertFalse(shown.scene.isMoving)
    }

    @Test
    fun `a finished habit waits, then goes down to Completed`() {
        val first = ask(run, read)

        val held = ask(ran, read)
        assertEquals(expected = first.scene, actual = held.scene)
        assertEquals(expected = setOf(HabitId("Run")), actual = mover.held)

        mover.release(HabitId("Run"))
        val moved = ask(ran, read)
        assertEquals(expected = GridMove.TO_COMPLETED, actual = moved.scene.move)
        assertEquals(expected = listOf("todo-Run"), actual = moved.scene.leaving.map { it.key })
        assertEquals(expected = 2, actual = moved.scene.entering.size)
        assertTrue((moved.scene.leaving.single() as TileItem).tile.tile.complete)
    }

    @Test
    fun `taken back while it waits, nothing moves at all`() {
        val first = ask(run, read)
        ask(ran, read)

        val back = ask(run, read)

        assertEquals(expected = first.scene, actual = back.scene)
        assertEquals(expected = emptySet(), actual = mover.held)
    }

    @Test
    fun `a finished habit taken back goes up again`() {
        ask(ran, read)

        assertEquals(expected = GridMove.BACK, actual = ask(run, read).scene.move)
    }

    @Test
    fun `into a folded Completed section a Tile only leaves`() {
        ask(run, read, tileOf("Old", value = 100), folded = true)
        ask(ran, read, tileOf("Old", value = 100), folded = true)
        mover.release(HabitId("Run"))

        val moved = ask(ran, read, tileOf("Old", value = 100), folded = true)

        assertEquals(expected = GridMove.TO_COMPLETED, actual = moved.scene.move)
        assertEquals(expected = emptySet(), actual = moved.scene.entering)
    }

    @Test
    fun `folding, resizing and another day`() {
        val old = ran.copy(tile = ran.tile.copy(id = HabitId("Old")))
        ask(run, old)
        assertEquals(
            expected = GridMove.FOLD,
            actual = ask(run, old, folded = true).scene.move,
        )

        ask(run, read, isEditing = true)
        val wide = ask(tileOf("Run", wide = true), read, isEditing = true)
        assertEquals(expected = GridMove.ARRANGE, actual = wide.scene.move)

        assertEquals(expected = GridMove.NONE, actual = ask(read, daysLater = 1).scene.move)
    }

    @Test
    fun `without movement nothing waits and nothing glides`() {
        ask(run, read, motion = MotionLevel.NONE)

        val done = ask(ran, read, motion = MotionLevel.NONE)

        assertEquals(expected = emptySet(), actual = mover.held)
        assertEquals(expected = GridMove.NONE, actual = done.scene.move)
    }

    @Test
    fun `an interrupted movement goes on from what the eye sees`() {
        val first = ask(run, read)
        first.scene.placed(
            GridPlaces(
                rects = mapOf("todo-Read" to Rect(left = 0f, top = 100f, right = 50f, bottom = 200f)),
                height = 200,
            ),
        )

        val moved = ask(tileOf("Run", wide = true), read, isEditing = true)

        assertEquals(
            expected = Rect(left = 0f, top = 100f, right = 50f, bottom = 200f),
            actual = moved.scene.visible().rects.getValue("todo-Read"),
        )
        assertEquals(expected = 200, actual = moved.scene.heightOnTheWay(height = 400))
    }
}
