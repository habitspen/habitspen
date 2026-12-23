package com.habitspen.feature.today.grid

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.habitspen.core.model.HabitId
import com.habitspen.feature.today.TodayTile

/** How long a finger rests on a Tile before Edit layout starts. */
private const val HOLD_TO_EDIT_MS = 500L

/** How long it rests in Edit layout before the Tile lifts; a quick swipe still scrolls. */
private const val HOLD_TO_LIFT_MS = 180L
private const val FRAME_MS = 16f
private const val SLOWEST = 0.2f

/** What the grid's finger needs from the screen; read anew at every touch. */
// Reason: one bundle of what the finger reads and what it reports, handed over whole.
@Suppress("LongParameterList")
internal class EditTouch(
    val scene: () -> GridScene,
    val tiles: () -> List<TodayTile>,
    val isEditing: () -> Boolean,
    val isFree: () -> Boolean,
    val onEnter: () -> Unit,
    val onLift: () -> Unit,
    val onTraded: () -> Unit,
    val onDrop: (List<HabitId>) -> Unit,
)

/** Holding a Tile starts Edit layout and lifts the Tile in the same go; in Edit layout it lifts it. */
internal suspend fun PointerInputScope.detectTileDrag(drag: EditDrag, touch: EditTouch) {
    awaitEachGesture {
        // Circles, bars and icons take their own touches; this is for the Tile's body.
        val down = awaitFirstDown()
        val places = touch.scene().places ?: return@awaitEachGesture
        val tile = touch.tiles().firstOrNull { tile ->
            rectOf(tile, places)?.contains(down.position) == true
        } ?: return@awaitEachGesture
        val wasEditing = touch.isEditing()
        if (!isHeld(down, if (wasEditing) HOLD_TO_LIFT_MS else HOLD_TO_EDIT_MS)) return@awaitEachGesture
        touch.onLift()
        if (!wasEditing) touch.onEnter()
        val rect = rectOf(tile, touch.scene().places ?: places) ?: return@awaitEachGesture
        drag.finger(down.position)
        drag.lift(tile = tile, at = rect, all = touch.tiles(), isFree = touch.isFree())
        if (follow(down, drag, touch)) drag.drop()?.let(touch.onDrop) else drag.forget()
    }
}

private fun rectOf(tile: TodayTile, places: GridPlaces) =
    places.rects[TileItem.keyOf(tile.id, completed = false)] ?: places.rects[TileItem.keyOf(tile.id, completed = true)]

/** True when the finger stays where it is for [holdMs]. */
private suspend fun AwaitPointerEventScope.isHeld(down: PointerInputChange, holdMs: Long): Boolean {
    val left = withTimeoutOrNull(holdMs) {
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
            val still = change != null && change.pressed && !change.isConsumed
            if (!still || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
        }
        true
    }
    return left == null
}

/** Follows the finger until it lifts (true) or the touch is taken away (false). */
private suspend fun AwaitPointerEventScope.follow(
    down: PointerInputChange,
    drag: EditDrag,
    touch: EditTouch,
): Boolean {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
        if (change == null || (change.pressed && change.isConsumed)) return false
        val by = change.positionChange()
        change.consume()
        if (!change.pressed) return true
        if (by != Offset.Zero) {
            drag.finger(change.position)
            drag.carry(by = by, touch = touch, nowMs = change.uptimeMillis)
        }
    }
}

/** Moves the lifted Tile and lets it change places with the one it is over. */
private fun EditDrag.carry(by: Offset, touch: EditTouch, nowMs: Long) {
    moveBy(by)
    val places = touch.scene().places ?: return
    if (trade(places = places, nowMs = nowMs)) touch.onTraded()
}

/** Scrolls while the lifted Tile is near the top or above the tab bar. */
internal suspend fun Density.scrollWhileDragging(
    drag: EditDrag,
    touch: EditTouch,
    scroll: ScrollState,
    windowHeight: Int,
) {
    val top = 60.dp.toPx()
    val bottom = 150.dp.toPx()
    val step = 10.dp.toPx()
    var last = withFrameMillis { it }
    while (drag.lifted != null) {
        val now = withFrameMillis { it }
        val frames = (now - last) / FRAME_MS
        last = now
        val below = drag.fingerY - (windowHeight - bottom)
        val speed = when {
            drag.fingerY < top -> -((top - drag.fingerY) / top).coerceIn(minimumValue = SLOWEST, maximumValue = 1f)
            below > 0f -> (below / bottom).coerceIn(minimumValue = SLOWEST, maximumValue = 1f)
            else -> 0f
        }
        val done = if (speed == 0f) 0f else scroll.dispatchRawDelta(speed * step * frames)
        if (done != 0f) drag.carry(by = Offset(x = 0f, y = done), touch = touch, nowMs = now)
    }
}
