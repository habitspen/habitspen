package com.habitspen.feature.journal.tab

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** Up to this many screenfuls the list scrolls; further it fades, jumps and glides in. */
private const val SCROLLS_UP_TO = 1.8f
private const val SCROLL_MS = 300
private const val FADE_OUT_MS = 110
private const val FADE_IN_MS = 220

/**
 * What the jump button knows: which end it leads to, and how the jump there looks.
 *
 * @param turnPx how far a drag must go one way before the button turns round.
 * @param glidePx how far the list glides in after a long jump.
 */
@Stable
internal class ScrollJump(private val list: LazyListState, private val turnPx: Float, private val glidePx: Float) {
    private val up = mutableStateOf(false)

    /** True when the button leads to the top. */
    val leadsUp: Boolean get() = up.value

    /** The list's opacity while a long jump hides it. */
    val opacity = Animatable(1f)

    /** Where the list glides in from after a long jump; it is this far off while it is invisible. */
    private val glide = mutableFloatStateOf(0f)

    val glideFrom: Float get() = glide.floatValue

    private var travelled = 0f

    /** Heights seen so far, by place in the list: a lazy list doesn't know the others. */
    private val heights = HashMap<Int, Int>()

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            moved(-consumed.y)
            return Offset.Zero
        }
    }

    /** [pixels] is how far the list moved, positive towards the end. */
    fun moved(pixels: Float) {
        if (pixels == 0f) return
        if ((travelled > 0f && pixels < 0f) || (travelled < 0f && pixels > 0f)) travelled = 0f
        travelled += pixels
        if (abs(travelled) >= turnPx) {
            up.value = travelled < 0f
            travelled = 0f
        }
    }

    /** At either end there is only one way to go. */
    fun settled(atTop: Boolean, atEnd: Boolean) {
        if (atTop) {
            up.value = false
        } else if (atEnd) {
            up.value = true
        }
    }

    /** Remembers the heights of what is on screen. */
    fun measured() {
        for (item in list.layoutInfo.visibleItemsInfo) heights[item.index] = item.size
    }

    /** Goes to the end the button points at. A touch stops it, as it stops any scroll. */
    suspend fun go(motion: HpMotion) {
        val toTop = leadsUp
        val last = list.layoutInfo.totalItemsCount - 1
        if (last < 0) return
        if (!motion.isFull) {
            jump(toTop, last)
            return
        }
        val distance = distance(toTop, last)
        val screen = list.layoutInfo.viewportSize.height
        if (distance <= screen * SCROLLS_UP_TO) {
            val by = if (toTop) -distance else distance
            list.animateScrollBy(by, motion.slide(SCROLL_MS, HpEasing.EaseOutCubic))
            // The heights were a guess: finish what is left.
            list.scrollBy(if (toTop) -screen.toFloat() else screen.toFloat())
            return
        }
        try {
            opacity.animateTo(0f, motion.fade(FADE_OUT_MS, HpEasing.EaseIn))
            jump(toTop, last)
            glide.floatValue = if (toTop) -glidePx else glidePx
            opacity.animateTo(1f, motion.fade(FADE_IN_MS, HpEasing.EaseOutCubic))
        } finally {
            glide.floatValue = 0f
            // A touch cancels the jump; the list must not stay faded.
            withContext(NonCancellable) { opacity.snapTo(1f) }
        }
    }

    private suspend fun jump(toTop: Boolean, last: Int) {
        if (toTop) {
            list.scrollToItem(0)
        } else {
            list.scrollToItem(last)
            list.scrollBy(Float.MAX_VALUE)
        }
    }

    /** About how far that end is. */
    private fun distance(toTop: Boolean, last: Int): Float {
        measured()
        if (heights.isEmpty()) return 0f
        val usual = heights.values.average().toFloat()
        fun height(index: Int) = heights[index]?.toFloat() ?: usual
        val first = list.firstVisibleItemIndex
        val above = (0 until first).sumOf { height(it).toDouble() }.toFloat() + list.firstVisibleItemScrollOffset
        if (toTop) return above
        val all = (0..last).sumOf { height(it).toDouble() }.toFloat() + list.layoutInfo.afterContentPadding
        return (all - above - list.layoutInfo.viewportSize.height).coerceAtLeast(0f)
    }
}
