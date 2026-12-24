package com.habitspen.feature.stats.trend

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import kotlin.math.abs

/**
 * A finger on the chart: moving along it reads the days under it, a tap reads one day. A finger
 * that goes up or down first is left to the page.
 */
internal suspend fun PointerInputScope.detectChartTouch(onDragTo: (x: Float) -> Unit, onTap: (x: Float) -> Unit) {
    awaitEachGesture { followFinger(down = awaitFirstDown(), onDragTo = onDragTo, onTap = onTap) }
}

/** Follows one finger from where it came down until it lifts, or until the page takes it. */
private suspend fun AwaitPointerEventScope.followFinger(
    down: PointerInputChange,
    onDragTo: (x: Float) -> Unit,
    onTap: (x: Float) -> Unit,
) {
    var moved = Offset.Zero
    var isReading = false
    var change = next(down)
    while (change != null && change.pressed) {
        moved += change.positionChange()
        if (!isReading && isUpOrDown(moved)) return
        isReading = isReading || abs(moved.x) > viewConfiguration.touchSlop
        if (isReading) {
            onDragTo(change.position.x)
            change.consume()
        }
        change = next(down)
    }
    if (change != null) {
        if (!isReading) onTap(change.position.x)
        change.consume()
    }
}

/** The finger's next move, or null once something else has taken it. */
private suspend fun AwaitPointerEventScope.next(down: PointerInputChange): PointerInputChange? =
    awaitPointerEvent().changes.firstOrNull { it.id == down.id }?.takeUnless { it.isConsumed }

private fun AwaitPointerEventScope.isUpOrDown(moved: Offset): Boolean =
    abs(moved.y) > viewConfiguration.touchSlop && abs(moved.y) > abs(moved.x)
