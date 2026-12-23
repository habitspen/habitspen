package com.habitspen.feature.today.grid

import androidx.compose.runtime.Immutable
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.TodayGroup
import com.habitspen.feature.today.TodayTile
import com.habitspen.feature.today.TodayTiles

internal const val COMPLETED_HEADING = "completed"

/** One thing in the grid. Its [key] says which thing it is and in which part it stands. */
@Immutable
internal sealed interface GridItem {
    val key: String
    val wide: Boolean
}

/**
 * A Tile. Its key changes with its part, so a finished habit fades out where it was and fades in
 * under Completed instead of flying across the screen.
 */
@Immutable
internal data class TileItem(val tile: TodayTile, val completed: Boolean) : GridItem {
    override val key: String get() = keyOf(tile.id, completed)
    override val wide: Boolean get() = tile.tile.wide

    companion object {
        fun keyOf(id: HabitId, completed: Boolean): String = (if (completed) "done-" else "todo-") + id.value
    }
}

/** The heading of [group], or of the Completed section for null. */
@Immutable
internal data class HeadingItem(val group: TodayGroup?, val folded: Boolean) : GridItem {
    override val key: String get() = group?.let { "group-${it.id.value}" } ?: COMPLETED_HEADING
    override val wide: Boolean get() = true
}

/**
 * The grid from top to bottom (G24): Tiles without a Group, each Group that still has something to
 * do, then the Completed section without Group headings. A day that is still to come has no
 * Completed section. A folded part keeps only its heading. Habits in [held] were just finished and
 * stay where they are for a moment.
 */
internal fun gridItems(grid: TodayTiles, isFuture: Boolean, held: Set<HabitId>): List<GridItem> {
    val (completed, open) = grid.tiles.partition { !isFuture && it.tile.complete && it.id !in held }
    return openItems(grid, open) + completedItems(grid, completed)
}

private fun openItems(grid: TodayTiles, open: List<TodayTile>): List<GridItem> = buildList {
    addTiles(open.filter { it.group == null }, completed = false)
    for (group in grid.groups) {
        val tiles = open.filter { it.group == group.id }
        if (tiles.isEmpty()) continue
        add(HeadingItem(group = group, folded = group.folded))
        if (!group.folded) addTiles(tiles, completed = false)
    }
}

/** In the Groups' order, as they stood above. */
private fun completedItems(grid: TodayTiles, completed: List<TodayTile>): List<GridItem> = buildList {
    if (completed.isEmpty()) return@buildList
    add(HeadingItem(group = null, folded = grid.completedFolded))
    if (grid.completedFolded) return@buildList
    addTiles(completed.filter { it.group == null }, completed = true)
    for (group in grid.groups) addTiles(completed.filter { it.group == group.id }, completed = true)
}

private fun MutableList<GridItem>.addTiles(tiles: List<TodayTile>, completed: Boolean) {
    tiles.mapTo(this) { TileItem(it, completed = completed) }
}
