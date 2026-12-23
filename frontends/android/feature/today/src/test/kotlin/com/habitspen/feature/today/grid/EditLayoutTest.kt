package com.habitspen.feature.today.grid

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.habitspen.feature.today.TodayTile
import com.habitspen.feature.today.tileOf
import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val WIDTH = 160f
private const val HEIGHT = 120f
private const val GAP = 14f
private const val ROUNDS = 200
private const val STEPS = 30

/** T-10, T-11 and G25: a Tile in Edit layout never leaves its own part. */
class EditLayoutTest {

    private val drag = EditDrag(DragSizes(slack = 16f, inset = 4f, again = 16f))
    private val alpha = tileOf("Alpha")
    private val bravo = tileOf("Bravo")
    private val charlie = tileOf("Charlie")
    private val delta = tileOf("Delta", value = 100)
    private val echo = tileOf("Echo", value = 100)
    private val water = tileOf("Water", group = "health")
    private val all = listOf(alpha, delta, bravo, echo, water, charlie)

    /** One column: the open Tiles, the Group's, and the finished ones. */
    private fun places(tiles: List<TodayTile>): GridPlaces {
        val parts = tiles.sortedBy {
            if (it.tile.complete) {
                2
            } else if (it.group != null) {
                1
            } else {
                0
            }
        }
        val rects = parts.mapIndexed { index, tile ->
            val top = index * (HEIGHT + GAP)
            TileItem.keyOf(tile.id, tile.tile.complete) to
                Rect(left = 0f, top = top, right = WIDTH, bottom = top + HEIGHT)
        }
        return GridPlaces(rects = rects.toMap(), height = (parts.size * (HEIGHT + GAP)).toInt())
    }

    private fun lift(tile: TodayTile, isFree: Boolean = false) {
        val at = places(all).rects.getValue(TileItem.keyOf(tile.id, tile.tile.complete))
        drag.lift(tile = tile, at = at, all = all, isFree = isFree)
    }

    private fun names(): List<String> = drag.ordered(all).map { it.tile.name }

    @Test
    fun `over another Tile of its part it takes its place`() {
        lift(alpha)
        drag.moveBy(Offset(x = 0f, y = HEIGHT + GAP))

        assertTrue(drag.trade(places(all), nowMs = 1_000))

        assertEquals(expected = listOf("Delta", "Bravo", "Alpha", "Echo", "Water", "Charlie"), actual = names())
        assertEquals(expected = names(), actual = drag.drop()?.map { it.value })
        assertNull(drag.lifted)
    }

    @Test
    fun `inside its own place nothing changes`() {
        lift(alpha)
        drag.moveBy(Offset(x = 8f, y = 4f))

        assertFalse(drag.trade(places(all), nowMs = 1_000))
    }

    @Test
    fun `it can't be dragged far out of its part`() {
        val open = places(all).rects.getValue("todo-Charlie")
        lift(alpha)
        drag.moveBy(Offset(x = 0f, y = 5_000f))
        assertEquals(expected = open.bottom + 16f - HEIGHT, actual = drag.start.top + drag.offset(places(all)).y)

        lift(echo)
        drag.moveBy(Offset(x = 0f, y = -5_000f))
        val done = places(all).rects.getValue("done-Delta")
        assertEquals(expected = done.top - 16f, actual = drag.start.top + drag.offset(places(all)).y)
    }

    @Test
    fun `past the end of a free part it goes to the end`() {
        lift(alpha, isFree = true)
        drag.moveBy(Offset(x = 0f, y = 5_000f))

        assertTrue(drag.trade(places(all), nowMs = 1_000))

        assertEquals(expected = "Alpha", actual = drag.ordered(all).last { it.group == null }.tile.name)
    }

    @Test
    fun `two Tiles don't swap back and forth under a resting finger`() {
        lift(alpha)
        drag.moveBy(Offset(x = 0f, y = HEIGHT + GAP))
        assertTrue(drag.trade(places(all), nowMs = 1_000))

        assertFalse(drag.trade(places(all), nowMs = 1_100), "too soon")
        assertFalse(drag.trade(places(all), nowMs = 2_000), "the finger hasn't moved")
    }

    @Test
    fun `on a day to come done and not done are one part, Groups are not`() {
        lift(alpha, isFree = true)
        drag.moveBy(Offset(x = 0f, y = 4 * (HEIGHT + GAP)))

        assertTrue(drag.trade(places(all), nowMs = 1_000))

        assertEquals(expected = listOf("Delta", "Alpha").toSet(), actual = names().take(2).toSet())
    }

    @Test
    fun `wherever a finger goes, every part keeps its own Tiles`() {
        val random = Random(seed = 23)
        val partsBefore = parts(all)
        repeat(ROUNDS) {
            var tiles = all
            lift(all.random(random))
            var now = 0L
            repeat(STEPS) {
                now += 200
                val by = random.nextInt(from = -300, until = 300).toFloat()
                drag.moveBy(Offset(x = 0f, y = by))
                drag.trade(places(tiles), nowMs = now)
                tiles = drag.ordered(all)
            }
            assertEquals(expected = all.toSet(), actual = tiles.toSet())
            assertEquals(expected = partsBefore, actual = parts(tiles))
            drag.drop()
        }
    }

    /** Which places in the order belong to which part. */
    private fun parts(tiles: List<TodayTile>): Map<Pair<Boolean, String?>, Set<String>> =
        tiles.groupBy { it.tile.complete to it.group?.value }.mapValues { (_, part) ->
            part.mapTo(HashSet()) { it.tile.name }
        }
}
