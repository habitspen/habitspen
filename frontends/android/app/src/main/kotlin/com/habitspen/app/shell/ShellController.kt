package com.habitspen.app.shell

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.habitspen.core.designsystem.controls.HP_SLIDE_SPRING_DAMPING
import com.habitspen.core.designsystem.controls.HP_SLIDE_SPRING_STIFFNESS
import com.habitspen.core.designsystem.controls.HpTabSwipe
import com.habitspen.core.designsystem.controls.hpSlideTurn
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/** Tab tap slide duration in milliseconds (`_tabSwitchDuration`, stage-b.md §7). */
public const val SHELL_TAP_SLIDE_MS: Int = 240

/** Share of the width a slow drag must pass to go on to the next tab. */
public const val SHELL_SWIPE_TURN_SHARE: Float = 0.30f

/** Fling velocity threshold in dp/s (`hpSlideFlingVelocity`). */
public const val SHELL_SWIPE_FLING_DP: Float = 300f

/** How far the outer edges give, as a share of the width. */
public const val SHELL_EDGE_GIVE: Float = 0.08f

private const val PILL_GLIDE_MS = 280
private const val EDGE_RESISTANCE = 0.25f
private const val REDUCED_TURN_SHARE = 0.25f
private const val SPRING_THRESHOLD = 0.001f
private const val LEFTOVER_SHIFT = 0.0001f

/** What [ShellController] asks of the composition around it; always the latest values. */
internal class ShellSurroundings(
    val motion: State<HpMotion>,
    val haptics: State<HpHaptics>,
    val maySwipe: (HomeTab) -> Boolean,
    val flingThresholdPx: Float,
    val clearFocus: () -> Unit,
)

/**
 * Where the five tabs are, ported from `_HomeShellState` in `home_shell.dart` (SH-02, SH-03).
 *
 * At most two tabs are on screen: [active] and the one coming in beside it. [shift] says how far
 * across they are (-1..1 page widths) and is only read while placing or drawing (S1), so a drag
 * recomposes nothing. A tab stays in [composed] once it was shown (S5).
 */
@Stable
internal class ShellController(
    initial: HomeTab,
    private val scope: CoroutineScope,
    private val around: ShellSurroundings,
) {
    private var active: HomeTab by mutableStateOf(initial)
    private var incoming: HomeTab? by mutableStateOf(null)
    private var arriving: HomeTab? by mutableStateOf(null)
    private var side: Int by mutableIntStateOf(0)
    private var shift: Float by mutableFloatStateOf(0f)
    private var pill: Float by mutableFloatStateOf(initial.ordinal.toFloat())
    private var pillFollowsFinger: Boolean by mutableStateOf(false)
    private var reducedDx: Float = 0f
    private var slideJob: Job? = null
    private var pillJob: Job? = null
    private var coverJob: Job? = null

    /** Page width in pixels; set while measuring, read by gestures only. */
    var widthPx: Float = 1f

    /** Tabs that exist, shown or hidden. */
    var composed: Set<HomeTab> by mutableStateOf(setOf(initial))
        private set

    /** Opacity of the page canvas over a tab that was switched to under Reduce motion. */
    var cover: Float by mutableFloatStateOf(0f)
        private set

    /** Whether that cover is there at all. */
    var isCovered: Boolean by mutableStateOf(false)
        private set

    /** The tab the bar marks: the one being slid to, else the one shown. */
    val selected: HomeTab
        get() = arriving ?: active

    val isSwipeEnabled: Boolean
        get() = around.maySwipe(selected)

    val isAtRest: Boolean
        get() = incoming == null && !pillFollowsFinger

    /** What a row inside a tab gets, to hand the rest of its drag to the tabs. */
    val handOver: HpTabSwipe = HpTabSwipe(
        isEnabled = { isSwipeEnabled },
        start = ::startDrag,
        dragBy = ::dragBy,
        end = ::endDrag,
    )

    fun isShown(tab: HomeTab): Boolean = tab == active || tab == incoming

    /** Horizontal place of [tab] in page widths. */
    fun offsetOf(tab: HomeTab): Float {
        val moved = shift.coerceIn(minimumValue = -1f, maximumValue = 1f)
        return if (tab == active) -moved else side - moved
    }

    /** Where the bar's pill sits, as a continuous tab index. */
    fun barPosition(): Float = if (pillFollowsFinger) {
        val moved = shift.coerceIn(minimumValue = -1f, maximumValue = 1f)
        (active.ordinal + moved).coerceIn(minimumValue = 0f, maximumValue = HomeTab.entries.lastIndex.toFloat())
    } else {
        pill
    }

    /** Makes [tab] exist without showing it. */
    fun prepare(tab: HomeTab) {
        if (tab !in composed) composed = composed + tab
    }

    /** Goes to [target] as a tap does (`_selectTab`). */
    fun select(target: HomeTab) {
        if (target == selected) {
            land(target)
            return
        }
        tickAndClearFocus()
        val motion = around.motion.value
        if (motion.isFull) {
            slideTo(target)
        } else {
            land(target)
            if (motion.isFadesOnly) fadeCoverAway(motion)
        }
    }

    /** Shows [target] without moving to it, as when a page over the tabs closes onto it. */
    fun jumpTo(target: HomeTab) {
        around.clearFocus()
        land(target)
    }

    fun startDrag() {
        around.clearFocus()
        slideJob?.cancel()
        pillJob?.cancel()
        reducedDx = 0f
        val landing = arriving
        if (landing != null) catchMidSlide(landing)
        pillFollowsFinger = around.motion.value.isFull
    }

    /** Moves the pages with the finger, over several tabs if it goes that far (`_onTabDragUpdate`). */
    fun dragBy(dxPx: Float) {
        if (!around.motion.value.isFull) {
            reducedDx += dxPx
            return
        }
        val step = -dxPx / widthPx
        val last = HomeTab.entries.lastIndex
        var index = active.ordinal
        var moved = shift + step
        if ((index == 0 && moved < 0f) || (index == last && moved > 0f)) {
            moved = (shift + step * EDGE_RESISTANCE)
                .coerceIn(minimumValue = -SHELL_EDGE_GIVE, maximumValue = SHELL_EDGE_GIVE)
        }
        while (moved >= 1f && index < last) {
            index++
            moved -= 1f
        }
        while (moved <= -1f && index > 0) {
            index--
            moved += 1f
        }
        if (index != active.ordinal) tickAndClearFocus()
        show(tab = HomeTab.entries[index], beside = moved.sign.toInt())
        shift = moved
    }

    /** Settles after the finger let go (`_onTabDragEnd`): a flick the other way cancels the drag. */
    fun endDrag(velocityPx: Float) {
        if (!around.motion.value.isFull) {
            val turn = turnFor(position = -reducedDx / widthPx, velocityPx = velocityPx, share = REDUCED_TURN_SHARE)
            HomeTab.entries.getOrNull(active.ordinal + turn)?.let(::select)
            return
        }
        val turn = turnFor(position = shift, velocityPx = velocityPx, share = SHELL_SWIPE_TURN_SHARE)
        val target = if (turn == 0) null else HomeTab.entries.getOrNull(active.ordinal + turn)
        if (target != null) {
            tickAndClearFocus()
            show(tab = active, beside = turn)
            arriving = target
        }
        springTo(end = if (target == null) 0 else turn, velocityPx = velocityPx)
    }

    private fun turnFor(position: Float, velocityPx: Float, share: Float): Int = hpSlideTurn(
        position = position,
        velocityPx = velocityPx,
        flingThresholdPx = around.flingThresholdPx,
        turnShare = share,
    )

    /** A drag that starts while a slide still runs goes on from where the pages are. */
    private fun catchMidSlide(landing: HomeTab) {
        val left = active
        val leftSide = -side
        val rest = (shift.coerceIn(minimumValue = -1f, maximumValue = 1f) - side)
            .coerceIn(minimumValue = -1f, maximumValue = 1f)
        active = landing
        arriving = null
        incoming = left.takeIf { abs(rest) > LEFTOVER_SHIFT }
        side = if (incoming == null) 0 else leftSide
        shift = rest
    }

    private fun show(tab: HomeTab, beside: Int) {
        val neighbour = if (beside == 0) null else HomeTab.entries.getOrNull(tab.ordinal + beside)
        neighbour?.let(::prepare)
        active = tab
        incoming = neighbour
        side = if (neighbour == null) 0 else beside
    }

    private fun slideTo(target: HomeTab) {
        val from = selected
        val pillFrom = barPosition()
        slideJob?.cancel()
        prepare(target)
        active = from
        incoming = target
        arriving = target
        side = (target.ordinal - from.ordinal).sign
        shift = 0f
        pill = pillFrom
        pillFollowsFinger = false
        glidePillTo(target)
        val end = side.toFloat()
        slideJob = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = end,
                animationSpec = around.motion.value.slide(
                    durationMs = SHELL_TAP_SLIDE_MS,
                    easing = HpEasing.EaseOutCubic,
                ),
            ) { value, _ -> shift = value }
            settleOn(target)
        }
    }

    private fun springTo(end: Int, velocityPx: Float) {
        slideJob?.cancel()
        slideJob = scope.launch {
            animate(
                initialValue = shift,
                targetValue = end.toFloat(),
                initialVelocity = -velocityPx / widthPx,
                animationSpec = around.motion.value.physicsSpring(
                    dampingRatio = HP_SLIDE_SPRING_DAMPING,
                    stiffness = HP_SLIDE_SPRING_STIFFNESS,
                    visibilityThreshold = SPRING_THRESHOLD,
                ),
            ) { value, _ -> shift = value }
            pill = selected.ordinal.toFloat()
            settleOn(selected)
        }
    }

    private fun glidePillTo(target: HomeTab) {
        pillJob?.cancel()
        pillJob = scope.launch {
            animate(
                initialValue = pill,
                targetValue = target.ordinal.toFloat(),
                animationSpec = around.motion.value.navGlide(durationMs = PILL_GLIDE_MS),
            ) { value, _ -> pill = value }
        }
    }

    /** Shows [target] at once, dropping whatever was moving. */
    private fun land(target: HomeTab) {
        slideJob?.cancel()
        pillJob?.cancel()
        prepare(target)
        pill = target.ordinal.toFloat()
        settleOn(target)
    }

    private fun settleOn(target: HomeTab) {
        active = target
        arriving = null
        incoming = null
        side = 0
        shift = 0f
        pillFollowsFinger = false
    }

    private fun fadeCoverAway(motion: HpMotion) {
        coverJob?.cancel()
        cover = 1f
        isCovered = true
        coverJob = scope.launch {
            animate(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = motion.fade(durationMs = SHELL_TAP_SLIDE_MS),
            ) { value, _ -> cover = value }
            isCovered = false
        }
    }

    private fun tickAndClearFocus() {
        around.haptics.value.tick(HapticTick.LIGHT)
        around.clearFocus()
    }
}
