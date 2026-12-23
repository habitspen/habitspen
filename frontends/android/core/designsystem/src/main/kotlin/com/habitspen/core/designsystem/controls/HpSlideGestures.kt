package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import kotlin.math.sign

/** A finger that stood still this long before it let go doesn't flick (Flutter's `VelocityTracker`). */
private const val STOPPED_AFTER_MS = 40L

/**
 * Which way a released slide goes: `1` to the next page, `-1` to the previous one, `0` back to rest
 * (`_onDragEnd` in `hp_slide_pager.dart`, `_onTabDragEnd` in `home_shell.dart`).
 *
 * [position] is how far the pages have moved in page widths, positive towards the next one. A flick
 * faster than [flingThresholdPx] turns the page it heads to, or cancels a drag the other way; a slow
 * drag turns past [turnShare].
 */
public fun hpSlideTurn(position: Float, velocityPx: Float, flingThresholdPx: Float, turnShare: Float): Int {
    val leaning = position.sign.toInt()
    if (abs(velocityPx) > flingThresholdPx) {
        val heading = -velocityPx.sign.toInt()
        return if (leaning == 0 || leaning == heading) heading else 0
    }
    return if (abs(position) > turnShare) leaning else 0
}

private enum class SlidePhase { PENDING, SLIDING, YIELDED }

/**
 * Sideways drags that leave vertical scrolling and inner sliders alone. Once the finger has moved
 * sideways past the touch slop, [mayStart] decides (`goingNext` is true for a drag to the left);
 * a refused drag stays unconsumed, so an outer slider can take it.
 */
public suspend fun PointerInputScope.detectHpSlide(
    mayStart: (goingNext: Boolean) -> Boolean,
    onStart: () -> Unit,
    onDrag: (dxPx: Float) -> Unit,
    onEnd: (velocityPx: Float) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
        var phase = SlidePhase.PENDING
        var lastMoveMs = down.uptimeMillis
        horizontalDrag(down.id) { change ->
            tracker.addPosition(change.uptimeMillis, change.position)
            lastMoveMs = change.uptimeMillis
            when (phase) {
                SlidePhase.PENDING -> {
                    phase = phaseAfter(change.position - down.position, viewConfiguration.touchSlop, mayStart)
                    if (phase == SlidePhase.SLIDING) {
                        change.consume()
                        onStart()
                    }
                }

                SlidePhase.SLIDING -> {
                    val dx = change.positionChange().x
                    change.consume()
                    onDrag(dx)
                }

                SlidePhase.YIELDED -> Unit
            }
        }
        if (phase == SlidePhase.SLIDING) {
            val stoodStillMs = currentEvent.changes.maxOf { it.uptimeMillis } - lastMoveMs
            onEnd(if (stoodStillMs > STOPPED_AFTER_MS) 0f else tracker.calculateVelocity().x)
        }
    }
}

private fun phaseAfter(moved: Offset, slop: Float, mayStart: (goingNext: Boolean) -> Boolean): SlidePhase = when {
    abs(moved.y) > slop && abs(moved.y) > abs(moved.x) -> SlidePhase.YIELDED
    abs(moved.x) < slop -> SlidePhase.PENDING
    mayStart(moved.x < 0f) -> SlidePhase.SLIDING
    else -> SlidePhase.YIELDED
}

internal fun <T : Any> Modifier.slideDrag(holder: SlidePagerHolder<T>): Modifier = pointerInput(holder) {
    detectHpSlide(
        mayStart = holder::mayStartDrag,
        onStart = holder::startDrag,
        onDrag = holder::dragBy,
        onEnd = holder::endDrag,
    )
}

/** TalkBack actions that turn one page ("Previous week", "Next week"). */
internal fun <T : Any> Modifier.slideA11y(
    holder: SlidePagerHolder<T>,
    prevLabel: String?,
    nextLabel: String?,
): Modifier {
    val actions = buildList {
        if (prevLabel != null && holder.neighbour(-1) != null) {
            add(CustomAccessibilityAction(label = prevLabel) { holder.turn(-1) })
        }
        if (nextLabel != null && holder.neighbour(1) != null) {
            add(CustomAccessibilityAction(label = nextLabel) { holder.turn(1) })
        }
    }
    return if (actions.isEmpty()) this else semantics { customActions = actions }
}
