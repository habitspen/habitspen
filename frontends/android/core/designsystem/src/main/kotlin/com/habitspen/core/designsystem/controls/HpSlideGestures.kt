package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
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
        val finger = SlideFinger(down = down, slop = viewConfiguration.touchSlop, mayStart = mayStart)
        fun move(change: PointerInputChange) {
            val wasSliding = finger.isSliding
            val dx = finger.follow(change)
            if (finger.isSliding) {
                if (!wasSliding) onStart()
                change.consume()
                onDrag(dx)
            }
        }
        horizontalDrag(down.id, ::move)
        // A busy phone can deliver the entire swipe with the lift, without a move event.
        val lifted = currentEvent.changes.firstOrNull {
            it.id == down.id && !it.pressed && !it.isConsumed && it.position != it.previousPosition
        }
        if (lifted != null) move(lifted)
        if (finger.isSliding) {
            onEnd(finger.velocityAt(currentEvent.changes.maxOf { it.uptimeMillis }))
        }
    }
}

/** One finger that went [down]: whether it slides the pages, how far and how fast. */
private class SlideFinger(
    private val down: PointerInputChange,
    private val slop: Float,
    private val mayStart: (goingNext: Boolean) -> Boolean,
) {
    private val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    private var phase = SlidePhase.PENDING
    private var travelledX = 0f
    private var lastMoveMs = down.uptimeMillis

    val isSliding: Boolean get() = phase == SlidePhase.SLIDING

    /**
     * Follows [change] and returns how far it slides the pages. A slow phone hands over a whole flick
     * as one change; the way the finger went is then in its history.
     *
     * A row may move under the finger, as the Routine cards do on a page their own drag slides. So a
     * step is measured between two places read at the same moment, never against one read earlier.
     */
    fun follow(change: PointerInputChange): Float {
        val onlyLift = !isSliding && !change.pressed
        var from = change.previousPosition
        var dx = 0f
        for (past in change.historical) {
            dx += step(from = from, to = past.position, atMs = past.uptimeMillis)
            from = past.position
        }
        dx += step(from = from, to = change.position, atMs = change.uptimeMillis)
        return if (onlyLift) change.position.x - change.previousPosition.x else dx
    }

    private fun step(from: Offset, to: Offset, atMs: Long): Float {
        val dx = to.x - from.x
        travelledX += dx
        tracker.addPosition(atMs, Offset(x = down.position.x + travelledX, y = to.y))
        lastMoveMs = atMs
        if (isSliding) return dx
        if (phase == SlidePhase.PENDING) {
            phase = phaseAfter(Offset(x = travelledX, y = to.y - down.position.y), slop, mayStart)
        }
        return 0f
    }

    /** The finger's sideways speed when it let go at [upMs]; none if it had stood still. */
    fun velocityAt(upMs: Long): Float {
        val stoodStill = upMs - lastMoveMs > STOPPED_AFTER_MS
        return if (stoodStill) 0f else tracker.calculateVelocity().x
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
