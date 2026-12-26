package com.habitspen.core.ui.tile

import org.junit.jupiter.api.Test
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val GAP = 14
private const val ROUNDS = 500

/** Tiles pack exactly as in today's app (T-06, `_RenderMasonry` in `today_habit_grid.dart`). */
class TilePackingTest {

    private fun half(height: Int) = PackItem(wide = false, height = height)
    private fun wide(height: Int) = PackItem(wide = true, height = height)
    private fun heading(height: Int, above: Int) =
        PackItem(wide = true, height = height, breakBefore = above, tight = true)

    private fun places(vararg items: PackItem): List<Pair<Int, Int>> =
        packTiles(items.toList(), GAP).spots.map { it.column to it.top }

    @Test
    fun `half Tiles go where the column ends higher, the left one when both end alike`() {
        assertEquals(
            expected = listOf(0 to 0, 1 to 0, 1 to 94, 0 to 114),
            actual = places(half(100), half(80), half(20), half(50)),
        )
        assertEquals(expected = listOf(0 to 0, 1 to 0, 0 to 114), actual = places(half(100), half(100), half(50)))
    }

    @Test
    fun `a wide Tile starts below both columns and both go on below it`() {
        assertEquals(
            expected = listOf(0 to 0, 1 to 0, 0 to 114, 0 to 192, 1 to 192),
            actual = places(half(80), half(100), wide(64), half(10), half(10)),
        )
    }

    @Test
    fun `a heading keeps its own room above and none below`() {
        assertEquals(
            expected = listOf(0 to 0, 0 to 120, 0 to 160, 1 to 160),
            actual = places(half(100), heading(height = 40, above = 20), half(10), half(10)),
        )
        assertEquals(expected = listOf(0 to 0, 0 to 40), actual = places(heading(height = 40, above = 20), half(10)))
    }

    @Test
    fun `the grid ends with its lowest Tile, without a gap`() {
        assertEquals(expected = 100, actual = packTiles(listOf(half(80), half(100)), GAP).height)
        assertEquals(expected = 0, actual = packTiles(emptyList(), GAP).height)
    }

    @Test
    fun `nothing ever overlaps`() {
        val random = Random(seed = 17)
        repeat(ROUNDS) {
            val items = List(random.nextInt(from = 1, until = 20)) {
                when (random.nextInt(until = 5)) {
                    0 -> wide(random.nextInt(from = 60, until = 140))
                    1 -> heading(height = 40, above = 18)
                    else -> half(random.nextInt(from = 110, until = 220))
                }
            }
            val packed = packTiles(items, GAP)
            for (column in 0..1) {
                val ends = items.zip(packed.spots)
                    .filter { (item, spot) -> item.wide || spot.column == column }
                    .map { (item, spot) -> spot.top to spot.top + item.height }
                assertTrue(ends.zipWithNext().all { (above, below) -> above.second <= below.first }, "$items")
            }
        }
    }
}
