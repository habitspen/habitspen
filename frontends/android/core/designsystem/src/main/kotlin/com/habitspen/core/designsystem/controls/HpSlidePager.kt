package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Critically damped spring stiffness matching `hpSlideSpring` in `hp_slide_pager.dart`. */
public const val HP_SLIDE_SPRING_STIFFNESS: Float = 320f

/** Critically damped spring ratio (no bounce). */
public const val HP_SLIDE_SPRING_DAMPING: Float = 1.0f

/** Programmatic glide duration matching `hpSlideGlideDuration`. */
public const val HP_SLIDE_GLIDE_MS: Int = 380

/** Fling velocity threshold in dp/s matching `hpSlideFlingVelocity`. */
public const val HP_SLIDE_FLING_VELOCITY_DP: Float = 300f

/** Distance fraction required to turn a page on a slow drag (`hpSlideTurnShare`). */
public const val HP_SLIDE_TURN_SHARE: Float = 0.35f

/** Maximum rubber-band overscroll share at the outer edges (12%). */
public const val HP_SLIDE_EDGE_STRETCH: Float = 0.12f

/**
 * Snapshot of [HpSlidePager]'s live position (`HpSlideState` in `hp_slide_pager.dart`).
 */
@Immutable
public data class HpSlideState<T : Any>(
    /** Currently resting page. */
    val shown: T,
    /** Neighbouring page sliding in beside [shown], or `null` at rest. */
    val incoming: T?,
    /** Side of [incoming]: `+1` right, `-1` left, `0` none. */
    val dir: Int,
    /** Progress in `-1f..1f` (positive moves toward the right neighbour). */
    val t: Float,
)

/**
 * Shared state between an [HpSlidePager] and an [HpSlideLabel] moving with it.
 */
@Stable
public class HpSlideController<T : Any> {
    internal var stateHolder: HpSlideState<T>? by mutableStateOf(null)

    /** Latest pager position, or `null` before the first frame. */
    public val state: HpSlideState<T>?
        get() = stateHolder

    internal fun update(next: HpSlideState<T>) {
        stateHolder = next
    }
}

/** Remembers a scoped [HpSlideController]. */
@Composable
public fun <T : Any> rememberHpSlideController(): HpSlideController<T> = remember { HpSlideController() }

/**
 * Finger-following two-page slider (`HpSlidePager` in `hp_slide_pager.dart`, stage-b.md §5):
 * - Renders at most two pages strictly side by side (never overlapping) and smoothly interpolates
 *   container height between them.
 * - Settles on a critically damped spring (`stiffness = 320`, `damping = 1.0`) preserving fling
 *   velocity, turning past 35% or faster than 300 dp/s.
 * - Reports [onSettled] only after coming to rest so heavy work never stutters the slide.
 * - Supports `yieldAtEdges` so outer pagers (main bottom tabs) can take over past the first/last
 *   page instead of rubber-banding.
 */
// Reason: public pager API mirrors Flutter's HpSlidePager parameters with defaults for optional behaviours.
@Suppress("LongParameterList")
@Composable
public fun <T : Any> HpSlidePager(
    current: T,
    prev: (T) -> T?,
    next: (T) -> T?,
    compare: (T, T) -> Int,
    onSettled: (T) -> Unit,
    modifier: Modifier = Modifier,
    controller: HpSlideController<T>? = null,
    glideChanges: Boolean = true,
    pageGap: Dp = 0.dp,
    yieldAtEdges: Boolean = false,
    swipeEnabled: Boolean = true,
    prevActionLabel: String? = null,
    nextActionLabel: String? = null,
    pageContent: @Composable (T) -> Unit,
) {
    val holder = rememberSlidePagerHolder(
        initial = current,
        prev = prev,
        next = next,
        onSettled = onSettled,
        pageGap = pageGap,
        yieldAtEdges = yieldAtEdges,
        swipeEnabled = swipeEnabled,
    )
    SlidePagerEffects(
        current = current,
        compare = compare,
        glideChanges = glideChanges,
        controller = controller,
        holder = holder,
    )
    SlidePagerLayout(
        holder = holder,
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .slideA11y(
                shown = holder.shown,
                prev = prev,
                next = next,
                prevLabel = prevActionLabel,
                nextLabel = nextActionLabel,
                onJump = { target -> holder.callbacks.latestOnSettled.value(target) },
            )
            .slideDrag(holder),
        pageContent = pageContent,
    )
}

internal data class SlidePagerCallbacks<T : Any>(
    val latestPrev: State<(T) -> T?>,
    val latestNext: State<(T) -> T?>,
    val latestOnSettled: State<(T) -> Unit>,
    val latestSwipeEnabled: State<Boolean>,
    val latestYieldAtEdges: State<Boolean>,
    val latestMotion: State<HpMotion>,
)

@Stable
internal class SlidePagerHolder<T : Any>(
    initial: T,
    val scope: CoroutineScope,
    val touchSlop: Float,
    val flingThresholdPx: Float,
    val gapPx: Float,
    val callbacks: SlidePagerCallbacks<T>,
) {
    val pos: Animatable<Float, *> = Animatable(0f)
    var shown: T by mutableStateOf(initial)
    var incoming: T? by mutableStateOf(null)
    var dir: Int by mutableIntStateOf(0)
    var widthPx: Float by mutableFloatStateOf(1f)

    fun resetTo(target: T) {
        shown = target
        incoming = null
        dir = 0
        scope.launch { pos.snapTo(0f) }
    }

    fun updateDragDirection(t: Float) {
        val targetDir = when {
            t > 0f -> 1
            t < 0f -> -1
            else -> 0
        }
        if (targetDir != dir) {
            dir = targetDir
            incoming = neighborFor(targetDir)
        }
        scope.launch { pos.snapTo(if (callbacks.latestMotion.value.isFull) t else 0f) }
    }

    fun neighborFor(direction: Int): T? = when (direction) {
        1 -> callbacks.latestNext.value(shown)
        -1 -> callbacks.latestPrev.value(shown)
        else -> null
    }

    fun finishDrag(velocityPx: Float, finalT: Float) {
        settleAfterDrag(
            scope = scope,
            pos = pos,
            currentT = finalT,
            velocityPx = velocityPx,
            widthPx = widthPx.coerceAtLeast(1f),
            flingThresholdPx = flingThresholdPx,
            incoming = incoming,
            dir = dir,
            motion = callbacks.latestMotion.value,
            onFinished = { landed ->
                if (landed != null && landed != shown) {
                    resetTo(landed)
                    callbacks.latestOnSettled.value(landed)
                } else {
                    resetTo(shown)
                }
            },
        )
    }
}

// Reason: internal remember helper collects pager configuration inputs once per scope.
@Suppress("LongParameterList")
@Composable
private fun <T : Any> rememberSlidePagerHolder(
    initial: T,
    prev: (T) -> T?,
    next: (T) -> T?,
    onSettled: (T) -> Unit,
    pageGap: Dp,
    yieldAtEdges: Boolean,
    swipeEnabled: Boolean,
): SlidePagerHolder<T> {
    val motion = HpTheme.motion
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val scope = rememberCoroutineScope()
    val callbacks = SlidePagerCallbacks(
        latestPrev = rememberUpdatedState(prev),
        latestNext = rememberUpdatedState(next),
        latestOnSettled = rememberUpdatedState(onSettled),
        latestSwipeEnabled = rememberUpdatedState(swipeEnabled),
        latestYieldAtEdges = rememberUpdatedState(yieldAtEdges),
        latestMotion = rememberUpdatedState(motion),
    )
    val flingPx = with(density) { HP_SLIDE_FLING_VELOCITY_DP.dp.toPx() }
    val gapPx = with(density) { pageGap.toPx() }
    return remember(scope, touchSlop, flingPx, gapPx) {
        SlidePagerHolder(
            initial = initial,
            scope = scope,
            touchSlop = touchSlop,
            flingThresholdPx = flingPx,
            gapPx = gapPx,
            callbacks = callbacks,
        )
    }
}

@Composable
private fun <T : Any> SlidePagerEffects(
    current: T,
    compare: (T, T) -> Int,
    glideChanges: Boolean,
    controller: HpSlideController<T>?,
    holder: SlidePagerHolder<T>,
) {
    LaunchedEffect(controller, holder) {
        if (controller == null) return@LaunchedEffect
        snapshotFlow {
            HpSlideState(shown = holder.shown, incoming = holder.incoming, dir = holder.dir, t = holder.pos.value)
        }.collect { state -> controller.update(state) }
    }
    LaunchedEffect(current) {
        if (current == holder.shown && holder.incoming == null) return@LaunchedEffect
        val cmp = compare(current, holder.shown)
        if (cmp == 0 || !glideChanges || !holder.callbacks.latestMotion.value.isFull) {
            holder.shown = current
            holder.incoming = null
            holder.dir = 0
            holder.pos.snapTo(0f)
            return@LaunchedEffect
        }
        val stepDir = if (cmp > 0) 1 else -1
        holder.incoming = current
        holder.dir = stepDir
        holder.pos.snapTo(0f)
        holder.pos.animateTo(
            targetValue = stepDir.toFloat(),
            animationSpec = holder.callbacks.latestMotion.value.slide(durationMs = HP_SLIDE_GLIDE_MS),
        )
        holder.shown = current
        holder.incoming = null
        holder.dir = 0
        holder.pos.snapTo(0f)
    }
}

@Composable
private fun <T : Any> SlidePagerLayout(
    holder: SlidePagerHolder<T>,
    modifier: Modifier,
    pageContent: @Composable (T) -> Unit,
) {
    Layout(
        content = {
            key(holder.shown) {
                Box(modifier = Modifier.fillMaxWidth()) { pageContent(holder.shown) }
            }
            val nextPage = holder.incoming
            if (nextPage != null && nextPage != holder.shown) {
                key(nextPage) {
                    Box(modifier = Modifier.fillMaxWidth()) { pageContent(nextPage) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val pageWidth = constraints.maxWidth.coerceAtLeast(1)
        holder.widthPx = pageWidth.toFloat()
        val childConstraints = constraints.copy(minWidth = pageWidth, maxWidth = pageWidth, minHeight = 0)
        val shownPlaceable = measurables[0].measure(childConstraints)
        val incomingPlaceable = measurables.getOrNull(1)?.measure(childConstraints)
        val t = holder.pos.value
        val progress = abs(t).coerceIn(minimumValue = 0f, maximumValue = 1f)
        val layoutHeight = if (incomingPlaceable != null) {
            (shownPlaceable.height + (incomingPlaceable.height - shownPlaceable.height) * progress).roundToInt()
        } else {
            shownPlaceable.height
        }
        val stride = pageWidth + holder.gapPx
        layout(width = pageWidth, height = layoutHeight) {
            val shownX = (-t * stride).roundToInt()
            shownPlaceable.placeRelative(x = shownX, y = 0)
            if (incomingPlaceable != null && holder.dir != 0) {
                val incomingX = (shownX + holder.dir * stride).roundToInt()
                incomingPlaceable.placeRelative(x = incomingX, y = 0)
            }
        }
    }
}

/**
 * Label header synced to an [HpSlideController] (`HpSlideLabel` in `hp_slide_pager.dart`).
 */
@Composable
public fun <T : Any> HpSlideLabel(
    controller: HpSlideController<T>,
    fallback: T,
    labelFor: (T) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = HpType.heading(sizeSp = 18f),
    color: Color = HpTheme.colors.ink,
) {
    val state = controller.state
    val shown = state?.shown ?: fallback
    val incoming = state?.incoming
    val t = state?.t ?: 0f
    val progress = abs(t).coerceIn(minimumValue = 0f, maximumValue = 1f)
    val resolvedStyle = style.copy(color = color)

    Box(modifier = modifier.clipToBounds()) {
        BasicText(
            text = labelFor(shown),
            style = resolvedStyle,
            modifier = Modifier.graphicsLayer {
                alpha = 1f - progress
                translationX = -t * 24f
            },
        )
        if (incoming != null && incoming != shown && progress > 0.01f) {
            BasicText(
                text = labelFor(incoming),
                style = resolvedStyle,
                modifier = Modifier.graphicsLayer {
                    alpha = progress
                    translationX = (state.dir - t) * 24f
                },
            )
        }
    }
}
