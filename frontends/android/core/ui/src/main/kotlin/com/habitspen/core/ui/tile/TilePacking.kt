package com.habitspen.core.ui.tile

/** One thing in the grid, as the packing sees it. */
public data class PackItem(
    /** True when it goes across both columns. */
    val wide: Boolean,
    /** Its height. */
    val height: Int,
    /** A heading's room above it, used only when something stands above. */
    val breakBefore: Int = 0,
    /** True when what follows starts right under it, without a gap: a heading. */
    val tight: Boolean = false,
)

/** Where [packTiles] puts one thing: its column (0 or 1) and its top edge. */
public data class PackSpot(
    /** 0 on the left or across, 1 on the right. */
    val column: Int,
    /** Distance from the top of the grid. */
    val top: Int,
)

/** All the places, and how tall the grid is. */
public data class PackedTiles(
    /** One place per thing, in the order given. */
    val spots: List<PackSpot>,
    /** The grid's height. */
    val height: Int,
)

/** A heading keeps its own distance from what stands above, not the Tiles' gap. */
private fun belowAll(bottom: Int, item: PackItem): Int = if (bottom > 0) bottom + item.breakBefore else 0

/**
 * Places Tiles in two columns the way today's app does (`_RenderMasonry`): a half Tile goes into the
 * column that ends higher, the left one when both end alike; a wide one and a heading start below
 * both. [gap] is the room between Tiles.
 */
public fun packTiles(items: List<PackItem>, gap: Int): PackedTiles {
    val next = intArrayOf(0, 0)
    var bottom = 0
    val spots = items.map { item ->
        val column = if (item.wide || next[0] <= next[1]) 0 else 1
        val top = when {
            item.tight -> belowAll(bottom, item)
            item.wide -> next.max()
            else -> next[column]
        }
        val end = top + item.height
        val following = if (item.tight) end else end + gap
        if (item.wide) next.fill(following) else next[column] = following
        bottom = maxOf(a = bottom, b = end)
        PackSpot(column = column, top = top)
    }
    return PackedTiles(spots = spots, height = bottom)
}
