package com.habitspen.feature.today.routines

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.today.TodayRoutines
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** The pull of Flutter's page snapping: mass 0.5, stiffness 100, damping ratio 1.1. */
private const val SNAP_STIFFNESS = Spring.StiffnessMediumLow / 2f
private const val SNAP_DAMPING = 1.1f
private const val ONE_CARD_MS = 380
private const val PER_CARD_MS = 90
private const val LONGEST_MS = 650
private const val FAR = 1.5f
private const val HEIGHT_MS = 300

/** How long the cards slide to one [distance] cards away (`currentSlideDuration`). */
internal fun cardSlideMs(distance: Float): Int =
    (ONE_CARD_MS + (distance.coerceAtLeast(1f) - 1f) * PER_CARD_MS).coerceAtMost(LONGEST_MS.toFloat()).roundToInt()

/** Which card a released drag at [position] settles on: a flick turns one card, else the nearest. */
internal fun cardAfterDrag(position: Float, velocityPx: Float, flingPx: Float, last: Int): Int {
    val heading = if (abs(velocityPx) > flingPx) -velocityPx.sign * 0.5f else 0f
    return (position + heading).roundToInt().coerceIn(minimumValue = 0, maximumValue = last)
}

/** The Routine cards as they stood when Android took the screen away: the middle one and the open ones. */
internal class KeptCards(val day: LocalDate, val active: RoutineId?, val open: Set<RoutineId>, val picked: Boolean)

/** Where the Routine cards stand, which ones are open, and how tall the row is. */
@Stable
internal class CarouselState(
    routines: TodayRoutines,
    private var day: LocalDate,
    private val scope: CoroutineScope,
    kept: KeptCards? = null,
) {
    /** What was kept counts only for the day it was kept on, and while its card is still there. */
    private val kept = kept?.takeIf { it.day == day }
    private val opensOn = this.kept?.active?.let { id -> routines.cards.indexOfFirst { it.id == id } }
        ?.takeIf { it >= 0 } ?: routines.first

    /** The card in the middle, counted from 0, with everything between two of them. */
    var position: Float by mutableFloatStateOf(opensOn.toFloat())
        private set

    /** The card that counts as the one in the middle. */
    var active: Int by mutableIntStateOf(opensOn)
        private set
    var openIds: Set<RoutineId> by mutableStateOf(this.kept?.open.orEmpty())
        private set

    private var ids = routines.cards.map { it.id }
    private val last get() = ids.lastIndex
    private var hadDue = routines.cards.any { it.total > 0 }
    private var picked = this.kept?.picked == true
    private var slide: Job? = null

    private var heightClock by mutableFloatStateOf(1f)
    private var heightFrom = 0
    private var heightDrawn = 0
    private var easing: Job? = null

    /** What a turned phone must not lose. */
    fun toKeep(): KeptCards = KeptCards(day = day, active = ids.getOrNull(active), open = openIds, picked = picked)

    /** Another day centres its own Routine again; ticks and minutes leave the cards where they are. */
    fun follow(routines: TodayRoutines, shownDay: LocalDate) {
        val hasDue = routines.cards.any { it.total > 0 }
        ids = routines.cards.map { it.id }
        when {
            shownDay != day -> {
                day = shownDay
                picked = false
                hadDue = hasDue
                openIds = emptySet()
                jumpTo(routines.first)
            }

            !picked && !hadDue && hasDue -> {
                hadDue = true
                jumpTo(routines.first)
            }

            active > last -> jumpTo(last)
        }
        if (hasDue) hadDue = true
    }

    private fun jumpTo(card: Int) {
        slide?.cancel()
        position = card.toFloat()
        active = card.coerceAtLeast(0)
    }

    /** How many cards further on the row can still go. */
    val cardsAhead: Float get() = (last - position).coerceAtLeast(0f)

    /** A drag past the last card, or before the first, belongs to the tabs. */
    fun mayDrag(goingNext: Boolean): Boolean = if (goingNext) active < last else active > 0

    fun startDrag() {
        slide?.cancel()
    }

    fun dragBy(cards: Float, motion: HpMotion) {
        moveTo((position + cards).coerceIn(minimumValue = 0f, maximumValue = last.toFloat().coerceAtLeast(0f)), motion)
    }

    fun endDrag(velocityPx: Float, flingPx: Float, stridePx: Float, motion: HpMotion) {
        val target = cardAfterDrag(position = position, velocityPx = velocityPx, flingPx = flingPx, last = last)
        glide(
            target = target,
            spec = motion.physicsSpring(dampingRatio = SNAP_DAMPING, stiffness = SNAP_STIFFNESS),
            velocity = -velocityPx / stridePx,
            motion = motion,
        )
    }

    /** Slides to [card]; false when it is there already. */
    fun goTo(card: Int, motion: HpMotion): Boolean {
        val target = card.coerceIn(minimumValue = 0, maximumValue = last.coerceAtLeast(0))
        if (target == active) return false
        picked = true
        val distance = abs(target - position)
        glide(
            target = target,
            spec = motion.motionTween(
                durationMs = cardSlideMs(distance),
                easing = if (distance > FAR) HpEasing.EaseInOutCubic else HpEasing.EaseSlide,
            ),
            velocity = 0f,
            motion = motion,
        )
        return true
    }

    fun toggle(id: RoutineId) {
        openIds = if (id in openIds) openIds - id else openIds + id
    }

    private fun glide(target: Int, spec: AnimationSpec<Float>, velocity: Float, motion: HpMotion) {
        slide?.cancel()
        slide = scope.launch {
            animate(
                initialValue = position,
                targetValue = target.toFloat(),
                initialVelocity = velocity,
                animationSpec = spec,
            ) { value, _ -> moveTo(value, motion) }
        }
    }

    private fun moveTo(value: Float, motion: HpMotion) {
        position = value
        val nearest = value.roundToInt().coerceIn(minimumValue = 0, maximumValue = last.coerceAtLeast(0))
        if (nearest == active) return
        picked = true
        active = nearest
        easeHeight(motion)
    }

    private fun easeHeight(motion: HpMotion) {
        easing?.cancel()
        if (!motion.isFull) {
            heightClock = 1f
            return
        }
        heightFrom = heightDrawn
        heightClock = 0f
        easing = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = motion.motionTween(HEIGHT_MS, easing = LinearEasing),
            ) { value, _ -> heightClock = value }
        }
    }

    /** The row's height for a middle card of [height]: another card eases it, a folding one leads it. */
    fun heightFor(height: Int): Int {
        val share = HpEasing.EaseSlide.transform(heightClock)
        heightDrawn = if (share >= 1f) height else (heightFrom + (height - heightFrom) * share).roundToInt()
        return heightDrawn
    }
}
