package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.habitspen.core.model.GroupId

/** The row of Reorder mode being dragged by its handle, and how far it has been pulled. */
@Stable
internal class RowDrag {
    private var dragged by mutableStateOf<String?>(null)
    private var pulled by mutableFloatStateOf(0f)

    /** The dragged row's key. */
    val key: String? get() = dragged

    /** How far it has been pulled, in pixels. */
    val offset: Float get() = pulled

    private val heights = mutableStateMapOf<String, Int>()

    fun measured(row: String, height: Int) {
        heights[row] = height
    }

    /** Starts dragging [row], unless another row is being dragged. */
    fun start(row: String): Boolean {
        if (dragged != null) return false
        dragged = row
        pulled = 0f
        return true
    }

    fun pull(by: Float) {
        pulled += by
    }

    fun stop() {
        dragged = null
        pulled = 0f
    }

    /** Ends the drag, and says which row of [rows] goes where; null when it stays. */
    fun drop(rows: List<ReorderRow>, spacing: Float): Pair<Int, Int>? {
        val from = rows.indexOfFirst { it.key == key }
        val to = target(rows, spacing)
        stop()
        return if (from >= 0 && to != from) from to to else null
    }

    /** The index in [rows] the dragged row would land at: past every row whose middle it crossed. */
    fun target(rows: List<ReorderRow>, spacing: Float): Int {
        val from = rows.indexOfFirst { it.key == key }
        if (from < 0) return from
        var top = 0f
        val tops = rows.map { row -> top.also { top += height(row) + spacing } }
        val middles = rows.indices.map { tops[it] + height(rows[it]) / 2f }
        val head = tops[from] + offset
        val foot = head + height(rows[from])
        var to = from
        while (to < rows.lastIndex && middles[to + 1] < foot) to++
        while (to > 0 && middles[to - 1] > head) to--
        return to
    }

    /** How far the row at [index] steps aside to open a gap at [to]. */
    fun stepAside(rows: List<ReorderRow>, index: Int, to: Int, spacing: Float): Float {
        // Asked of every row whenever the list changes: without a drag there is nothing to look for.
        if (key == null) return 0f
        val from = rows.indexOfFirst { it.key == key }
        if (from < 0 || index == from) return 0f
        val gap = height(rows[from]) + spacing
        return when (index) {
            in (from + 1)..to -> -gap
            in to..<from -> gap
            else -> 0f
        }
    }

    private fun height(row: ReorderRow): Float = (heights[row.key] ?: 0).toFloat()
}

/** While a Group's heading is dragged its habits fold under it. */
internal fun visibleRows(rows: List<ReorderRow>, dragged: String?): List<ReorderRow> {
    val group: GroupId = (rows.firstOrNull { it.key == dragged } as? ReorderRow.Heading)?.group?.id ?: return rows
    return rows.filterNot { it is ReorderRow.Item && it.groupId == group }
}

/** [rows] as they will read once the row at [from] is dropped at [to], before the store says so. */
internal fun movedRows(rows: List<ReorderRow>, from: Int, to: Int): List<ReorderRow> {
    val moved = rows.toMutableList().apply { add(to, removeAt(from)) }
    if (rows[from] !is ReorderRow.Heading) return numbered(moved)
    // A heading takes its habits with it: only the order of the Groups changes.
    val blocks = LinkedHashMap<String?, MutableList<ReorderRow>>()
    var under: String? = null
    for (row in rows) {
        if (row is ReorderRow.Heading) under = row.key
        blocks.getOrPut(under) { mutableListOf() }.add(row)
    }
    val order = moved.filterIsInstance<ReorderRow.Heading>()
    return numbered(blocks[null].orEmpty() + order.flatMap { blocks[it.key].orEmpty() })
}

/** A habit's arrows follow its place: only the first row can't step up, only the last one down. */
private fun numbered(rows: List<ReorderRow>): List<ReorderRow> = rows.mapIndexed { index, row ->
    if (row is ReorderRow.Item) row.copy(canUp = index > 0, canDown = index < rows.lastIndex) else row
}
