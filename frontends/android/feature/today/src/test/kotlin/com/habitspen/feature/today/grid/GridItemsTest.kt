package com.habitspen.feature.today.grid

import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.TodayGroup
import com.habitspen.feature.today.TodayTiles
import com.habitspen.feature.today.tileOf
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

/** T-10, T-11 and G24: what stands where on Today. */
class GridItemsTest {

    private val health = TodayGroup(id = GroupId("health"), name = "Health", folded = false)
    private val work = TodayGroup(id = GroupId("work"), name = "Work", folded = false)
    private val day = TodayTiles(
        tiles = listOf(
            tileOf("Mail", group = "work"),
            tileOf("Alpha"),
            tileOf("Delta", value = 100),
            tileOf("Vitamins", value = 100, group = "health"),
            tileOf("Water", value = 40, group = "health"),
            tileOf("Bravo"),
        ),
        groups = listOf(health, work),
    )

    private fun shown(grid: TodayTiles, isFuture: Boolean = false, held: Set<String> = emptySet()): List<String> =
        gridItems(grid = grid, isFuture = isFuture, held = held.mapTo(HashSet()) { HabitId(it) }).map { item ->
            when (item) {
                is HeadingItem -> "[${item.group?.name ?: "Completed"}]"
                is TileItem -> item.tile.tile.name
            }
        }

    @Test
    fun `ungrouped habits, then Groups, then what is completed`() {
        assertEquals(
            expected = "Alpha Bravo [Health] Water [Work] Mail [Completed] Delta Vitamins".split(" "),
            actual = shown(day),
        )
    }

    @Test
    fun `a Group with nothing left has no heading`() {
        val done = day.copy(tiles = day.tiles.map { if (it.tile.name == "Mail") tileOf("Mail", 100, "work") else it })

        assertEquals(
            expected = listOf("Alpha", "Bravo", "[Health]", "Water", "[Completed]", "Delta", "Vitamins", "Mail"),
            actual = shown(done),
        )
    }

    @Test
    fun `folded parts keep their heading only`() {
        val folded = day.copy(groups = listOf(health.copy(folded = true), work), completedFolded = true)

        assertEquals(
            expected = listOf("Alpha", "Bravo", "[Health]", "[Work]", "Mail", "[Completed]"),
            actual = shown(folded),
        )
    }

    @Test
    fun `a day to come has no Completed section`() {
        assertEquals(
            expected = listOf("Alpha", "Delta", "Bravo", "[Health]", "Vitamins", "Water", "[Work]", "Mail"),
            actual = shown(day, isFuture = true),
        )
    }

    @Test
    fun `a habit just finished waits in its place`() {
        assertEquals(
            expected = "Alpha Delta Bravo [Health] Water [Work] Mail [Completed] Vitamins".split(" "),
            actual = shown(day, held = setOf("Delta")),
        )
    }
}
