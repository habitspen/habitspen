package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first

/** Rows this close to the screen are built at once, so a quick finger finds no holes. */
private const val URGENT_SCREENS = 0.25f

/** Rows this close are built also while the page scrolls, a few in each frame. */
private const val NEAR_SCREENS = 1f
private const val ROWS_A_FRAME = 2

/** Where far rows aren't kept, one is let go this many screens away. */
private const val KEPT_SCREENS = 2f

/** After this many frames without movement the other rows are built too. */
private const val STILL_FRAMES = 12

/** What comes before the heights when a [NearRows] is saved: the width, the first and the last row built. */
private const val SAVED_HEAD = 3

/** Where a column of rows stands: its place in the window and where each row starts, then where it ends. */
private class View(val at: Offset, val screen: Int, val tops: IntArray) {
    val last: Int get() = tops.lastIndex - 1

    /** The rows on the screen and up to [screens] beside it. */
    fun rows(screens: Float): IntRange {
        val from = -at.y - screen * screens
        val to = -at.y + screen * (1 + screens)
        return (0..last).count { tops[it + 1] < from } until (0..last).count { tops[it] <= to }
    }
}

/**
 * Which rows of a [NearColumn] are built, and how tall each one was when it last was. Kept above the
 * column it remembers both while the column is gone, as during Reorder.
 *
 * With [keepsFarRows] all rows are built in the end and stay. Without it, for rows that would fill the
 * phone's memory, only those near the screen are.
 */
@Stable
internal class NearRows(
    private val atOnce: Int,
    private val keepsFarRows: Boolean = true,
    built: IntRange = 0 until atOnce,
    private var width: Int = 0,
    private var saved: List<Int> = emptyList(),
) {
    var built: IntRange by mutableStateOf(built)
        private set

    private var view: View? by mutableStateOf(null)
    private var stillFrames = 0
    private var keys: List<String> = emptyList()
    private val heights = HashMap<String, Int>()
    private var tops = IntArray(1)

    /** Goes back to the rows that can be seen; the others follow again in the quiet. */
    fun restart() {
        view?.let { built = it.rows(URGENT_SCREENS) }
    }

    /** An opened Group brings many rows at once: they are built like those of the first look. */
    fun follow(count: Int) {
        if (keys.isNotEmpty() && count > keys.size + atOnce) restart()
    }

    /** Puts [rows] of a column [columnWidth] wide under each other; [measured] are those that are built. */
    fun place(rows: List<String>, columnWidth: Int, measured: Map<Int, Int>, guess: (Int) -> Int): IntArray {
        if (columnWidth != width) {
            heights.clear()
            saved = emptyList()
            width = columnWidth
        }
        if (saved.size == rows.size) {
            rows.forEachIndexed { index, key -> if (saved[index] > 0) heights[key] = saved[index] }
        }
        saved = emptyList()
        for ((index, height) in measured) heights[rows[index]] = height
        keys = rows
        val now = IntArray(rows.size + 1)
        rows.forEachIndexed { index, key -> now[index + 1] = now[index] + (heights[key] ?: guess(index)) }
        if (!now.contentEquals(tops)) tops = now
        return tops
    }

    /** The column stands [at] this place of a window whose height is [screen]. */
    fun look(at: Offset, screen: Int) {
        val before = view
        if (before != null && before.at == at && before.screen == screen && before.tops === tops) return
        if (before?.at != at) stillFrames = 0
        val now = View(at = at, screen = screen, tops = tops)
        view = now
        val urgent = now.rows(URGENT_SCREENS)
        val have = kept(now)
        built = when {
            urgent.isEmpty() -> have
            have.isEmpty() || urgent.first > have.last + 1 || urgent.last < have.first - 1 -> urgent
            else -> have.first.coerceAtMost(urgent.first)..have.last.coerceAtLeast(urgent.last)
        }
    }

    /** What is built and may stay so. */
    private fun kept(now: View): IntRange {
        val last = built.last.coerceAtMost(tops.lastIndex.coerceAtLeast(atOnce) - 1)
        if (keepsFarRows) return built.first..last
        val room = now.rows(KEPT_SCREENS)
        return built.first.coerceAtLeast(room.first)..last.coerceAtMost(room.last)
    }

    /** Builds the other rows, a few in each frame, once the column was seen. */
    suspend fun buildRest() {
        while (true) {
            snapshotFlow { next(isStill = true) != built }.first { it }
            withFrameNanos {}
            built = next(isStill = ++stillFrames > STILL_FRAMES)
        }
    }

    /**
     * [built] and a few rows more: near ones first, the far ones only while nothing moves. A far row
     * above waits until it comes near unless its height is known, or it would push down what is read.
     */
    private fun next(isStill: Boolean): IntRange {
        val now = view ?: return built
        val near = now.rows(NEAR_SCREENS)
        val buildsFar = isStill && keepsFarRows
        var first = built.first
        var last = built.last
        repeat(ROWS_A_FRAME) {
            when {
                last < near.last -> last++
                first > near.first -> first--
                buildsFar && last < now.last -> last++
                buildsFar && first > 0 && keys.getOrNull(first - 1) in heights -> first--
            }
        }
        return first..last
    }

    fun toSave(): List<Int> = listOf(width, built.first, built.last) + saved.ifEmpty { keys.map { heights[it] ?: 0 } }
}

/** A [NearRows] that builds the first [atOnce] rows with its first frame, and outlives a turned phone. */
@Composable
internal fun rememberNearRows(atOnce: Int, keepsFarRows: Boolean = true): NearRows = rememberSaveable(
    keepsFarRows,
    saver = Saver<NearRows, ArrayList<Int>>(
        save = { ArrayList(it.toSave()) },
        restore = { all ->
            val (width, first, last) = all
            NearRows(
                atOnce = atOnce,
                keepsFarRows = keepsFarRows,
                built = first..last,
                width = width,
                saved = all.drop(SAVED_HEAD),
            )
        },
    ),
) { NearRows(atOnce = atOnce, keepsFarRows = keepsFarRows) }

/**
 * Rows under each other for a list inside a page that scrolls as a whole. The first look builds only
 * what can be seen; the others keep their room, the height they had or a guess, and follow in the
 * quiet. Once built they stay, so scrolling builds nothing, unless [near] keeps no far rows. A hidden
 * page isn't placed and its lifecycle stands still, so there nothing is built. The row whose key
 * [onTop] says is drawn over the others, as a dragged one is.
 */
@Composable
internal fun <T : Any> NearColumn(
    rows: List<T>,
    near: NearRows,
    keyOf: (T) -> String,
    guess: (T) -> Dp,
    modifier: Modifier = Modifier,
    onTop: () -> String? = { null },
    row: @Composable (index: Int, T) -> Unit,
) {
    val keys = remember(rows) { rows.map(keyOf).also { near.follow(it.size) } }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(near, owner) { owner.repeatOnLifecycle(Lifecycle.State.STARTED) { near.buildRest() } }
    val screen = LocalWindowInfo.current.containerSize.height.coerceAtLeast(1)
    Layout(
        content = {
            for (index in near.built) {
                val item = rows.getOrNull(index) ?: continue
                key(keys[index]) {
                    Box(modifier = Modifier.layoutId(index).fillMaxWidth()) { row(index, item) }
                }
            }
        },
        modifier = modifier.fillMaxWidth().onGloballyPositioned { near.look(it.positionInWindow(), screen) },
    ) { measurables, constraints ->
        val free = constraints.copy(minHeight = 0)
        val built = measurables.associate { checkNotNull(it.layoutId) as Int to it.measure(free) }
        val tops = near.place(
            rows = keys,
            columnWidth = constraints.maxWidth,
            measured = built.mapValues { it.value.height },
            guess = { guess(rows[it]).roundToPx() },
        )
        layout(width = constraints.maxWidth, height = tops.last()) {
            val top = onTop()
            for ((index, placeable) in built) {
                placeable.placeRelative(x = 0, y = tops[index], zIndex = if (keys[index] == top) 1f else 0f)
            }
        }
    }
}

/** About how tall a row with a badge, a name and a line under it is. */
@Composable
internal fun rowGuess(): Dp = 22.dp + (41.dp * LocalDensity.current.fontScale).coerceAtLeast(42.dp)
