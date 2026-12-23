package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.motion.HpMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.sign

private const val EDGE_RESISTANCE = 0.3f
private const val SPRING_THRESHOLD = 0.001f

/** What the caller of [HpSlidePager] passed in; always the latest values. */
// Reason: one field per parameter of HpSlidePager; grouping them would only add names.
@Suppress("LongParameterList")
internal class SlidePagerInputs<T : Any>(
    val prev: State<(T) -> T?>,
    val next: State<(T) -> T?>,
    val compare: State<(T, T) -> Int>,
    val onSettled: State<(T) -> Unit>,
    val glideChanges: State<Boolean>,
    val swipeEnabled: State<Boolean>,
    val yieldAtEdges: State<Boolean>,
    val motion: State<HpMotion>,
)

/** Where an [HpSlidePager] is, ported from `_HpSlidePagerState` in `hp_slide_pager.dart`. */
@Stable
internal class SlidePagerHolder<T : Any>(
    initial: T,
    private val scope: CoroutineScope,
    private val flingThresholdPx: Float,
    private val inputs: SlidePagerInputs<T>,
) {
    var shown: T by mutableStateOf(initial)
        private set
    var incoming: T? by mutableStateOf(null)
        private set
    var dir: Int by mutableIntStateOf(0)
        private set
    var position: Float by mutableFloatStateOf(0f)
        private set

    /** One page and its gap, so the finger moves it 1:1; set while measuring. */
    var stridePx: Float = 1f

    private var asked: T = initial
    private var heading: T = initial
    private var pending: T? = null
    private var dragging = false
    private var slideJob: Job? = null

    private val isSliding: Boolean
        get() = slideJob?.isActive == true

    fun neighbour(side: Int): T? = neighbourOf(page = shown, side = side)

    /** The parent now asks for [target]: glide there, or go on to it once the running slide is done. */
    fun follow(target: T) {
        val changed = !isSame(a = target, b = asked)
        asked = target
        if (isSliding) {
            if (changed) pending = target.takeUnless { isSame(a = it, b = heading) }
            return
        }
        if ((dragging && !changed) || isSame(a = target, b = shown)) return
        dragging = false
        moveTo(target)
    }

    /** Turns one page as a TalkBack action does; false when there is none or a slide is running. */
    fun turn(side: Int): Boolean {
        val target = neighbour(side)
        if (target == null || isSliding) return false
        if (inputs.motion.value.isFull) {
            glideTo(target = target, report = true)
        } else {
            incoming = target
            arrive(end = side, report = true)
        }
        return true
    }

    fun mayStartDrag(goingNext: Boolean): Boolean {
        if (!inputs.swipeEnabled.value) return false
        val page = if (isSliding) heading else shown
        return !inputs.yieldAtEdges.value || neighbourOf(page = page, side = if (goingNext) 1 else -1) != null
    }

    /** The finger wins over any slide that was running or queued. */
    fun startDrag() {
        slideJob?.cancel()
        pending = null
        dragging = true
    }

    fun dragBy(dxPx: Float) {
        if (!dragging) return
        val step = -dxPx / stridePx
        val side = (position + step).sign.toInt()
        var moved = position + step
        if (side != 0 && neighbour(side) == null) {
            moved = (position + step * EDGE_RESISTANCE)
                .coerceIn(minimumValue = -HP_SLIDE_EDGE_STRETCH, maximumValue = HP_SLIDE_EDGE_STRETCH)
        }
        moved = carryPastPages(moved)
        setIncomingFor(moved.sign.toInt())
        position = moved
    }

    fun endDrag(velocityPx: Float) {
        if (!dragging) return
        dragging = false
        val turn = hpSlideTurn(
            position = position,
            velocityPx = velocityPx,
            flingThresholdPx = flingThresholdPx,
            turnShare = HP_SLIDE_TURN_SHARE,
        )
        val end = if (neighbour(turn) == null) 0 else turn
        if (end != 0) setIncomingFor(end)
        heading = incoming?.takeIf { end != 0 } ?: shown
        slide(
            end = end,
            report = true,
            initialVelocity = -velocityPx / stridePx,
            spec = inputs.motion.value.physicsSpring(
                dampingRatio = HP_SLIDE_SPRING_DAMPING,
                stiffness = HP_SLIDE_SPRING_STIFFNESS,
                visibilityThreshold = SPRING_THRESHOLD,
            ),
        )
    }

    /** A long drag carries on past the incoming page; returns what is left of [moved]. */
    private fun carryPastPages(moved: Float): Float {
        var rest = moved
        var page: T? = neighbour(rest.toInt().sign)
        while (page != null) {
            val side = rest.toInt().sign
            shown = page
            rest -= side
            page = neighbour(rest.toInt().sign)
        }
        return rest.coerceIn(minimumValue = -1f, maximumValue = 1f)
    }

    private fun setIncomingFor(side: Int) {
        val page = neighbour(side)
        incoming = page
        dir = if (page == null) 0 else side
    }

    private fun moveTo(target: T) {
        if (inputs.glideChanges.value && inputs.motion.value.isFull) {
            glideTo(target = target, report = false)
        } else {
            shown = target
            rest()
        }
    }

    private fun glideTo(target: T, report: Boolean) {
        val side = if (inputs.compare.value(target, shown) > 0) 1 else -1
        heading = target
        incoming = target
        dir = side
        slide(
            end = side,
            report = report,
            initialVelocity = 0f,
            spec = inputs.motion.value.slide(durationMs = HP_SLIDE_GLIDE_MS),
        )
    }

    private fun slide(end: Int, report: Boolean, initialVelocity: Float, spec: FiniteAnimationSpec<Float>) {
        slideJob?.cancel()
        slideJob = scope.launch {
            animate(
                initialValue = position,
                targetValue = end.toFloat(),
                initialVelocity = initialVelocity,
                animationSpec = spec,
            ) { value, _ -> position = value }
            slideJob = null
            arrive(end = end, report = report)
        }
    }

    /** The motion has stopped at [end]; reports the page only now, so heavy work never stutters it. */
    private fun arrive(end: Int, report: Boolean) {
        val landed = incoming
        if (end != 0 && landed != null) shown = landed
        rest()
        val next = pending
        pending = null
        if (next != null) {
            if (!isSame(a = next, b = shown)) moveTo(next)
        } else if (report && !isSame(a = shown, b = asked)) {
            inputs.onSettled.value(shown)
        }
    }

    private fun rest() {
        incoming = null
        dir = 0
        position = 0f
    }

    private fun neighbourOf(page: T, side: Int): T? = when {
        side > 0 -> inputs.next.value(page)
        side < 0 -> inputs.prev.value(page)
        else -> null
    }

    private fun isSame(a: T, b: T): Boolean = inputs.compare.value(a, b) == 0
}
