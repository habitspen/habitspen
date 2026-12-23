package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.habitspen.core.designsystem.motion.HpMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

internal fun <T : Any> Modifier.slideA11y(
    shown: T,
    prev: (T) -> T?,
    next: (T) -> T?,
    prevLabel: String?,
    nextLabel: String?,
    onJump: (T) -> Unit,
): Modifier {
    val actions = buildList {
        val prevTarget = prev(shown)
        if (prevLabel != null && prevTarget != null) {
            add(
                CustomAccessibilityAction(label = prevLabel) {
                    onJump(prevTarget)
                    true
                },
            )
        }
        val nextTarget = next(shown)
        if (nextLabel != null && nextTarget != null) {
            add(
                CustomAccessibilityAction(label = nextLabel) {
                    onJump(nextTarget)
                    true
                },
            )
        }
    }
    return if (actions.isEmpty()) this else semantics { customActions = actions }
}

internal fun <T : Any> Modifier.slideDrag(holder: SlidePagerHolder<T>): Modifier = pointerInput(
    holder.shown,
    holder.callbacks.latestSwipeEnabled.value,
    holder.callbacks.latestYieldAtEdges.value,
) {
    if (!holder.callbacks.latestSwipeEnabled.value) return@pointerInput
    handleSlideGestures(
        touchSlop = holder.touchSlop,
        widthProvider = { holder.widthPx.coerceAtLeast(1f) },
        canGoPrev = { holder.callbacks.latestPrev.value(holder.shown) != null },
        canGoNext = { holder.callbacks.latestNext.value(holder.shown) != null },
        yieldAtEdges = holder.callbacks.latestYieldAtEdges.value,
        onDragStart = { direction ->
            holder.dir = direction
            holder.incoming = holder.neighborFor(direction)
        },
        onDragValue = holder::updateDragDirection,
        onDragEnd = { velocityPx, finalT -> holder.finishDrag(velocityPx = velocityPx, finalT = finalT) },
    )
}

// Reason: pointer gesture loop tracks touch slop, vertical-scroll yield, edge yield, and velocity in one pass.
@Suppress("LongParameterList", "CyclomaticComplexMethod", "CognitiveComplexMethod")
private suspend fun PointerInputScope.handleSlideGestures(
    touchSlop: Float,
    widthProvider: () -> Float,
    canGoPrev: () -> Boolean,
    canGoNext: () -> Boolean,
    yieldAtEdges: Boolean,
    onDragStart: (Int) -> Unit,
    onDragValue: (Float) -> Unit,
    onDragEnd: (velocityPx: Float, finalT: Float) -> Unit,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var totalDx = 0f
        var totalDy = 0f
        var started = false
        var yielded = false
        var lastBounded = 0f
        val tracker = VelocityTracker()
        tracker.addPosition(down.uptimeMillis, down.position)

        horizontalDrag(down.id) { change ->
            val delta = change.positionChange()
            totalDx += delta.x
            totalDy += delta.y
            tracker.addPosition(change.uptimeMillis, change.position)

            if (!started) {
                if (abs(totalDy) > touchSlop && abs(totalDy) > abs(totalDx)) {
                    yielded = true
                    return@horizontalDrag
                }
                if (abs(totalDx) < touchSlop) return@horizontalDrag
                val goingNext = totalDx < 0f
                val blockedEdge = if (goingNext) !canGoNext() else !canGoPrev()
                if (blockedEdge && yieldAtEdges) {
                    yielded = true
                    return@horizontalDrag
                }
                started = true
                onDragStart(if (goingNext) 1 else -1)
            }
            if (yielded) return@horizontalDrag

            change.consume()
            val rawT = -totalDx / widthProvider()
            lastBounded = applyEdgeResistance(rawT = rawT, canGoPrev = canGoPrev(), canGoNext = canGoNext())
            onDragValue(lastBounded)
        }

        if (started && !yielded) {
            onDragEnd(tracker.calculateVelocity().x, lastBounded)
        }
    }
}

private fun applyEdgeResistance(rawT: Float, canGoPrev: Boolean, canGoNext: Boolean): Float {
    if (rawT > 0f && !canGoNext) {
        return HP_SLIDE_EDGE_STRETCH * (rawT / (rawT + HP_SLIDE_EDGE_STRETCH))
    }
    if (rawT < 0f && !canGoPrev) {
        val mag = -rawT
        return -HP_SLIDE_EDGE_STRETCH * (mag / (mag + HP_SLIDE_EDGE_STRETCH))
    }
    return rawT.coerceIn(minimumValue = -1f, maximumValue = 1f)
}

// Reason: internal spring-settle helper forwards pager state and velocity without allocating a wrapper per fling.
@Suppress("LongParameterList")
internal fun <T : Any> settleAfterDrag(
    scope: CoroutineScope,
    pos: Animatable<Float, *>,
    currentT: Float,
    velocityPx: Float,
    widthPx: Float,
    flingThresholdPx: Float,
    incoming: T?,
    dir: Int,
    motion: HpMotion,
    onFinished: (T?) -> Unit,
) {
    val shouldTurn = incoming != null && shouldTurnPage(
        currentT = currentT,
        velocityPx = velocityPx,
        flingThresholdPx = flingThresholdPx,
        dir = dir,
    )
    val targetT = if (shouldTurn) dir.toFloat() else 0f
    val initialVelocityT = if (motion.isFull) -velocityPx / widthPx else 0f

    scope.launch {
        pos.animateTo(
            targetValue = targetT,
            initialVelocity = initialVelocityT,
            animationSpec = motion.physicsSpring(
                dampingRatio = HP_SLIDE_SPRING_DAMPING,
                stiffness = HP_SLIDE_SPRING_STIFFNESS,
            ),
        )
        onFinished(if (shouldTurn) incoming else null)
    }
}

private fun shouldTurnPage(currentT: Float, velocityPx: Float, flingThresholdPx: Float, dir: Int): Boolean {
    if (dir == 0) return false
    val fastFling = (dir == 1 && velocityPx < -flingThresholdPx) || (dir == -1 && velocityPx > flingThresholdPx)
    return fastFling || abs(currentT) >= HP_SLIDE_TURN_SHARE
}
