package com.habitspen.feature.today.grid

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.TodayTiles
import java.time.LocalDate

/** Tiles built with the first frame; the others follow when the grid knows what is near (S7). */
private const val BUILT_AT_ONCE = 14

/** What the grid is asked to show. */
internal data class GridRequest(
    val day: LocalDate,
    val grid: TodayTiles,
    val isFuture: Boolean,
    val isEditing: Boolean,
    val motion: HpMotion,
)

/** An arrangement and what stands in it. */
internal class Shown(val scene: GridScene, val items: List<GridItem>)

/**
 * Remembers what the grid showed, to work out how it gets to the next arrangement. It is asked
 * while composing, so the first frame of a movement already starts at the old places.
 */
@Stable
internal class GridMover {
    private var last: GridRequest? = null
    private var items: List<GridItem> = emptyList()
    private var scene: GridScene = settled(emptyList())
    private val waiting = LinkedHashSet<HabitId>()

    /** Goes up when a finished habit has waited long enough. */
    var releases: Int by mutableIntStateOf(0)
        private set

    /** Tiles far from the screen, drawn as empty boxes. */
    var far: Set<String> by mutableStateOf(emptySet())

    /** Habits just finished, which stay in place for a moment. */
    val held: Set<HabitId> get() = waiting.toSet()

    fun release(habit: HabitId) {
        if (waiting.remove(habit)) releases++
    }

    fun next(request: GridRequest): Shown {
        val before = last
        updateHeld(before, request)
        val nextItems = gridItems(grid = request.grid, isFuture = request.isFuture, held = waiting)
        val keys = nextItems.map { it.key + if (it.wide) "" else "-half" }
        if (before == null || items.isEmpty()) {
            far = nextItems.drop(BUILT_AT_ONCE).filterIsInstance<TileItem>().mapTo(HashSet()) { it.key }
        } else {
            far = farAfterFold(before = before, request = request, next = nextItems)
        }
        if (keys != scene.keys) scene = sceneFor(before = before, request = request, next = nextItems, keys = keys)
        last = request
        items = nextItems
        return Shown(scene = scene, items = nextItems)
    }

    /**
     * A part that opens or closes brings Tiles under its heading. The first of them are built with
     * the first frame, the other new ones follow when the grid knows what is near.
     */
    private fun farAfterFold(before: GridRequest, request: GridRequest, next: List<GridItem>): Set<String> {
        val old = items.filterIsInstance<HeadingItem>().associate { it.key to it.folded }
        val turned = next.indices.filter { i ->
            val heading = next[i] as? HeadingItem
            heading != null && old[heading.key] == !heading.folded
        }
        if (turned.isEmpty() || before.day != request.day) return far
        val near = turned.flatMapTo(HashSet()) { i ->
            next.drop(i + 1).filterIsInstance<TileItem>().take(BUILT_AT_ONCE).map { it.key }
        }
        val known = items.mapTo(HashSet()) { it.key }
        val new = next.filterIsInstance<TileItem>().map { it.key }.filter { it !in known }
        return far + new - near
    }

    /** A habit finished on the day in view waits in its place while its circle fills. */
    private fun updateHeld(before: GridRequest?, now: GridRequest) {
        val sameDay = before != null && before.day == now.day && !now.isFuture
        if (!sameDay || now.isEditing || !now.motion.isFull) {
            waiting.clear()
            return
        }
        val open = before.grid.tiles.filter { !it.tile.complete }.mapTo(HashSet()) { it.id }
        val done = now.grid.tiles.filter { it.tile.complete }.mapTo(HashSet()) { it.id }
        waiting.retainAll(done)
        waiting += done.filter { it in open }
    }

    private fun sceneFor(
        before: GridRequest?,
        request: GridRequest,
        next: List<GridItem>,
        keys: List<String>,
    ): GridScene {
        val move = moveTo(before, request, next)
        if (move == GridMove.NONE) return settled(keys)
        val old = items.associateBy { it.key }
        val new = next.associateBy { it.key }
        return GridScene(
            keys = keys,
            move = move,
            leaving = old.values.filter { it.key !in new }.map { it.asLeaving(request) },
            entering = new.keys - old.keys,
            before = scene.visible(),
            slides = request.motion.isFull,
        )
    }

    /** A Tile fades out as it looks now, with its circle filled, not as it was before the tick. */
    private fun GridItem.asLeaving(request: GridRequest): GridItem {
        if (this !is TileItem) return this
        val now = request.grid.tiles.firstOrNull { it.id == tile.id } ?: return this
        return copy(tile = now)
    }

    private fun moveTo(before: GridRequest?, now: GridRequest, next: List<GridItem>): GridMove {
        if (before == null || before.day != now.day || now.motion.isNone) return GridMove.NONE
        if (now.isEditing) return if (now.motion.isFull) GridMove.ARRANGE else GridMove.NONE
        val old = items.mapTo(HashSet()) { it.key }
        val came = next.filterIsInstance<TileItem>().filter { it.key !in old }
        val moved = came.filter { TileItem.keyOf(it.tile.id, !it.completed) in old }
        return when {
            moved.any { it.completed } -> GridMove.TO_COMPLETED

            moved.isNotEmpty() -> GridMove.BACK

            foldsOf(before) != foldsOf(now) -> GridMove.FOLD

            // From or into a folded Completed section: the Tile only comes, or only leaves.
            before.grid.tiles.map { it.id } == now.grid.tiles.map { it.id } ->
                if (came.isEmpty()) GridMove.TO_COMPLETED else GridMove.BACK

            else -> GridMove.NONE
        }
    }

    private fun foldsOf(request: GridRequest) =
        request.grid.groups.filter { it.folded }.map { it.id } to request.grid.completedFolded

    private fun settled(keys: List<String>) = GridScene(
        keys = keys,
        move = GridMove.NONE,
        leaving = emptyList(),
        entering = emptySet(),
        before = GridPlaces.NOWHERE,
        slides = false,
    )
}
