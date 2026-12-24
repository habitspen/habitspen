package com.habitspen.feature.today.grid

import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import kotlin.math.roundToInt

private const val TO_COMPLETED_MS = 650
private const val BACK_MS = 550
private const val FOLD_MS = 280
private const val ARRANGE_MS = 260
private const val GHOST_GONE = 0.54f
private const val HEADING_GONE = 0.55f
private const val APPEAR_FROM = 0.22f
private const val GHOST_SHRINK = 0.06f
private const val SAME_PLACE = 0.5f

/** Why the grid looks different from before. */
internal enum class GridMove(
    val durationMs: Int,
    val entersFromBelow: Boolean,
    /** Everything is moved by about the room of one Tile, so what is far from the screen stays far. */
    val isShort: Boolean = false,
) {
    /** Another day, or the first look: everything is simply there. */
    NONE(durationMs = 0, entersFromBelow = false),

    /** A habit was finished and goes down to Completed. */
    TO_COMPLETED(durationMs = TO_COMPLETED_MS, entersFromBelow = false, isShort = true),

    /** A finished habit was taken back. */
    BACK(durationMs = BACK_MS, entersFromBelow = true, isShort = true),

    /** A Group or the Completed section opened or closed. */
    FOLD(durationMs = FOLD_MS, entersFromBelow = false),

    /** Edit layout: Tiles make room, or one has another size. */
    ARRANGE(durationMs = ARRANGE_MS, entersFromBelow = false),
}

/** Where everything was drawn, and how tall the grid was. */
internal class GridPlaces(val rects: Map<String, Rect>, val height: Int) {
    companion object {
        val NOWHERE = GridPlaces(rects = emptyMap(), height = 0)
    }
}

/**
 * One arrangement of the grid and the way to it. [items] are what stands in it; [leaving] fade out
 * where they were. Everything that changes per frame is read while placing or drawing, so nothing
 * is composed during a movement (S1).
 */
@Stable
internal class GridScene(
    val keys: List<String>,
    val move: GridMove,
    val leaving: List<GridItem>,
    val entering: Set<String>,
    private val before: GridPlaces,
    private val slides: Boolean,
) {
    private var raw by mutableFloatStateOf(if (move == GridMove.NONE) 1f else 0f)

    /** True until the movement is over; then what was leaving is gone. */
    var isMoving: Boolean by mutableStateOf(move != GridMove.NONE)
        private set

    /** Far Tiles may come near while this goes on, so all of them have to be there. */
    val needsAll: Boolean get() = isMoving && !move.isShort

    /** The places of this arrangement, once it has been measured. */
    var places: GridPlaces? by mutableStateOf(null)
        private set

    suspend fun run(motion: HpMotion) {
        if (!isMoving) return
        animate(
            initialValue = raw,
            targetValue = 1f,
            animationSpec = if (slides) {
                motion.motionTween(move.durationMs, easing = LinearEasing)
            } else {
                motion.fade(move.durationMs, easing = LinearEasing)
            },
        ) { value, _ -> raw = value }
        isMoving = false
    }

    fun placed(now: GridPlaces) {
        val known = places
        if (known == null || known.height != now.height || known.rects != now.rects) places = now
    }

    /** The grid's height now, on its way to [height]. */
    fun heightOnTheWay(height: Int): Int {
        if (!slides || before.height == 0) return height
        val share = HpEasing.EaseSlide.transform(raw)
        return if (share >= 1f) height else (before.height + (height - before.height) * share).roundToInt()
    }

    /** Where a thing that is fading out stands. */
    fun oldPlace(key: String): Rect? = before.rects[key]

    /** How far [key] is still from the place at [rect]. */
    private fun distance(key: String, rect: Rect): Offset {
        if (!slides || key in entering) return Offset.Zero
        val old = before.rects[key] ?: return Offset.Zero
        val delta = old.topLeft - rect.topLeft
        return if (delta.getDistance() > SAME_PLACE) delta * (1f - HpEasing.EaseSlide.transform(raw)) else Offset.Zero
    }

    /** What the eye sees now; the next arrangement starts from here. */
    fun visible(): GridPlaces {
        val now = places ?: return before
        if (!isMoving) return now
        return GridPlaces(
            rects = now.rects.mapValues { (key, rect) -> rect.translate(distance(key, rect)) },
            height = heightOnTheWay(now.height),
        )
    }

    /** Draws [item], which stands at [rect]. */
    fun GraphicsLayerScope.drawStanding(item: GridItem, rect: Rect) {
        val away = distance(item.key, rect)
        translationX = away.x
        translationY = away.y
        if (item.key !in entering || raw >= 1f) return
        if (item is HeadingItem || !slides) {
            alpha = EaseOutCubic.transform(raw)
            return
        }
        val shown = EaseOutCubic.transform(((raw - APPEAR_FROM) / (1f - APPEAR_FROM)).coerceAtLeast(0f))
        alpha = shown
        translationY = 12.dp.toPx() * (1f - shown) * if (move.entersFromBelow) 1f else -1f
    }

    /** Draws something that is fading out. */
    fun GraphicsLayerScope.drawLeaving(item: GridItem) {
        val gone = if (item is HeadingItem) HEADING_GONE else GHOST_GONE
        val share = EaseOutCubic.transform((raw / if (slides) gone else 1f).coerceAtMost(1f))
        alpha = 1f - share
        if (!slides || item is HeadingItem) return
        scaleX = 1f - GHOST_SHRINK * share
        scaleY = scaleX
    }
}
