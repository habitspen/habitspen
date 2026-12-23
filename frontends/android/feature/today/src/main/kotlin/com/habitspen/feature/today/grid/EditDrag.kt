package com.habitspen.feature.today.grid

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.TodayTile
import com.habitspen.feature.today.samePart

private const val SWAP_PAUSE_MS = 150L

/** The distances of a drag in pixels. */
internal class DragSizes(
    /** How far a Tile may leave its part. */
    val slack: Float,
    /** How far inside another Tile the lifted one's middle must be. */
    val inset: Float,
    /** How far the finger goes before the same two Tiles trade places again. */
    val again: Float,
)

/**
 * The Tile under the finger in Edit layout. It trades places with Tiles of its own part only: the
 * same Group, and done or not done like itself, so a habit never changes its Group here (G25).
 */
@Stable
internal class EditDrag(private val sizes: DragSizes) {
    /** The lifted Tile, or null. */
    var lifted: TodayTile? by mutableStateOf(null)
        private set

    /** Where it was lifted. */
    var start: Rect = Rect.Zero
        private set

    /** The order while dragging, kept until the store has it too. */
    var order: List<HabitId>? by mutableStateOf(null)
        private set

    private var moved by mutableStateOf(Offset.Zero)
    private var tiles: List<TodayTile> = emptyList()
    private var isFree = false
    private var lastSwapAt = 0L
    private var lastTarget: HabitId? = null
    private var lastMiddle = Offset.Zero

    /** The grid on the screen, to know where the finger is while the list scrolls under it. */
    var grid: LayoutCoordinates? = null

    /** The finger's height in the window. */
    var fingerY: Float = 0f
        private set

    /** [all] in the order they are shown. */
    fun ordered(all: List<TodayTile>): List<TodayTile> {
        val places = order?.withIndex()?.associate { (index, id) -> id to index } ?: return all
        return all.sortedBy { places[it.id] ?: Int.MAX_VALUE }
    }

    /** Lifts [tile]; on a day still to come ([isFree]) there is only one part to stay in. */
    fun lift(tile: TodayTile, at: Rect, all: List<TodayTile>, isFree: Boolean) {
        start = at
        moved = Offset.Zero
        tiles = ordered(all)
        this.isFree = isFree
        lastTarget = null
        lastSwapAt = 0L
        order = tiles.map { it.id }
        lifted = tile
    }

    fun finger(at: Offset) {
        fingerY = (grid?.takeIf { it.isAttached }?.positionInWindow()?.y ?: 0f) + at.y
    }

    fun moveBy(by: Offset) {
        moved += by
    }

    /** Puts the Tile down and gives the new order, or null when nothing was lifted. */
    fun drop(): List<HabitId>? {
        if (lifted == null) return null
        lifted = null
        return order
    }

    /** Forgets the order of a drag: it was given up, or the store has it now. */
    fun forget() {
        lifted = null
        order = null
    }

    /** How far the lifted Tile stands from [start], never far outside its part. */
    fun offset(places: GridPlaces): Offset {
        if (isFree) return moved
        val part = partRects(places).takeIf { it.isNotEmpty() } ?: return moved
        val highest = part.minOf { it.second.top } - sizes.slack - start.top
        val lowest = part.maxOf { it.second.bottom } + sizes.slack - start.bottom
        return if (lowest < highest) {
            moved
        } else {
            moved.copy(y = moved.y.coerceIn(minimumValue = highest, maximumValue = lowest))
        }
    }

    private fun part(): List<TodayTile> {
        val dragged = lifted ?: return emptyList()
        return tiles.filter { if (isFree) it.group == dragged.group else it.samePart(dragged) }
    }

    private fun partRects(places: GridPlaces): List<Pair<HabitId, Rect>> = part().mapNotNull { tile ->
        val rect = places.rects[TileItem.keyOf(tile.id, completed = false)]
            ?: places.rects[TileItem.keyOf(tile.id, completed = true)]
        rect?.let { tile.id to it }
    }

    /** Trades places when the lifted Tile's middle has come over another. True when it did. */
    fun trade(places: GridPlaces, nowMs: Long): Boolean {
        val dragged = lifted?.id ?: return false
        if (nowMs - lastSwapAt < SWAP_PAUSE_MS) return false
        val middle = start.translate(offset(places)).center
        val target = targetAt(middle, dragged, partRects(places)) ?: return false
        if (target == lastTarget && (middle - lastMiddle).getDistance() < sizes.again) return false
        lastSwapAt = nowMs
        lastTarget = target
        lastMiddle = middle
        val from = tiles.indexOfFirst { it.id == dragged }
        val to = tiles.indexOfFirst { it.id == target }
        tiles = tiles.toMutableList().apply { add(index = to, element = removeAt(from)) }
        order = tiles.map { it.id }
        return true
    }

    private fun targetAt(middle: Offset, dragged: HabitId, part: List<Pair<HabitId, Rect>>): HabitId? {
        val others = part.filter { it.first != dragged }
        if (others.isEmpty() || part.any { it.first == dragged && it.second.contains(middle) }) return null
        others.firstOrNull { it.second.deflate(sizes.inset).contains(middle) }?.let { return it.first }
        // Dragged past the part's first or last row.
        val end = when {
            middle.y < part.minOf { it.second.top } -> part.first().first
            middle.y > part.maxOf { it.second.bottom } -> part.last().first
            else -> null
        }
        return end?.takeIf { it != dragged }
    }
}
