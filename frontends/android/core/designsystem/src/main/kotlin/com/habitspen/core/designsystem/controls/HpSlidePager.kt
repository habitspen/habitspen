package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

/** The kept pages are built this long after the first one. */
private const val PREPARE_AFTER_MS = 400L

/** How far a label drifts while it fades (`HpSlideLabel.drift`). */
private val LABEL_DRIFT = 28.dp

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
    internal var holder: SlidePagerHolder<T>? by mutableStateOf(null)

    /** Latest pager position, or `null` before the first frame. Read it while drawing, not composing. */
    public val state: HpSlideState<T>?
        get() = holder?.let {
            HpSlideState(
                shown = it.shown,
                incoming = it.incoming,
                dir = it.dir,
                t = it.position.coerceIn(minimumValue = -1f, maximumValue = 1f),
            )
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
 *   velocity, turning past 35% or faster than 300 dp/s; a flick back cancels the drag, and one long
 *   drag carries on over several pages.
 * - Reports [onSettled] only after coming to rest so heavy work never stutters the slide.
 * - Throws a page away once it has left, unless it is one of `keptPages`: those stay built, and the
 *   ones nobody has seen are built in a quiet moment. It is for a few heavy pages.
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
    keptPages: List<T> = emptyList(),
    pageContent: @Composable (T) -> Unit,
) {
    val holder = rememberSlidePagerHolder(
        initial = current,
        inputs = SlidePagerInputs(
            prev = rememberUpdatedState(prev),
            next = rememberUpdatedState(next),
            compare = rememberUpdatedState(compare),
            onSettled = rememberUpdatedState(onSettled),
            glideChanges = rememberUpdatedState(glideChanges),
            swipeEnabled = rememberUpdatedState(swipeEnabled),
            yieldAtEdges = rememberUpdatedState(yieldAtEdges),
            motion = rememberUpdatedState(HpTheme.motion),
        ),
    )
    SideEffect { controller?.holder = holder }
    LaunchedEffect(holder, current) { holder.follow(current) }
    var isPrepared by remember { mutableStateOf(false) }
    if (keptPages.isNotEmpty() && !isPrepared) {
        LaunchedEffect(holder) {
            delay(PREPARE_AFTER_MS)
            snapshotFlow { holder.incoming }.first { it == null }
            isPrepared = true
        }
    }

    SlidePagerLayout(
        holder = holder,
        kept = if (isPrepared) keptPages else emptyList(),
        gapPx = with(LocalDensity.current) { pageGap.toPx() },
        modifier = modifier
            .fillMaxWidth()
            .clipToBounds()
            .slideA11y(holder = holder, prevLabel = prevActionLabel, nextLabel = nextActionLabel)
            .slideDrag(holder),
        pageContent = pageContent,
    )
}

@Composable
private fun <T : Any> rememberSlidePagerHolder(initial: T, inputs: SlidePagerInputs<T>): SlidePagerHolder<T> {
    val scope = rememberCoroutineScope()
    val flingPx = with(LocalDensity.current) { HP_SLIDE_FLING_VELOCITY_DP.dp.toPx() }
    return remember(scope, flingPx) {
        SlidePagerHolder(initial = initial, scope = scope, flingThresholdPx = flingPx, inputs = inputs)
    }
}

@Composable
private fun <T : Any> SlidePagerLayout(
    holder: SlidePagerHolder<T>,
    kept: List<T>,
    gapPx: Float,
    modifier: Modifier,
    pageContent: @Composable (T) -> Unit,
) {
    Layout(
        content = {
            for (page in (listOfNotNull(holder.shown, holder.incoming) + kept).distinct()) {
                key(page) {
                    Box(modifier = Modifier.layoutId(page).fillMaxWidth()) { pageContent(page) }
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val pageWidth = constraints.maxWidth.coerceAtLeast(1)
        val stride = pageWidth + gapPx
        holder.stridePx = stride
        val childConstraints = constraints.copy(minWidth = pageWidth, maxWidth = pageWidth, minHeight = 0)
        // A kept page is measured too, so it is ready to slide in, but it isn't placed: nothing draws
        // it and TalkBack doesn't find it.
        val pages = measurables.associate { it.layoutId to it.measure(childConstraints) }
        val shownPlaceable = pages[holder.shown] ?: pages.values.first()
        val incomingPlaceable = pages[holder.incoming]
        val t = holder.position
        val progress = abs(t).coerceAtMost(1f)
        val layoutHeight = if (incomingPlaceable != null) {
            (shownPlaceable.height + (incomingPlaceable.height - shownPlaceable.height) * progress).roundToInt()
        } else {
            shownPlaceable.height
        }
        layout(width = pageWidth, height = layoutHeight) {
            val shownX = (-t * stride).roundToInt()
            shownPlaceable.placeRelative(x = shownX, y = 0)
            incomingPlaceable?.placeRelative(x = (shownX + holder.dir * stride).roundToInt(), y = 0)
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
    val shown by remember(controller, fallback) {
        derivedStateOf { controller.state?.takeIf { it.incoming != null }?.shown ?: fallback }
    }
    val incoming by remember(controller) { derivedStateOf { controller.state?.incoming } }
    val resolvedStyle = style.copy(color = color)

    Box(modifier = modifier.clipToBounds()) {
        BasicText(
            text = labelFor(shown),
            style = resolvedStyle,
            modifier = Modifier.graphicsLayer {
                val t = controller.state?.t ?: 0f
                alpha = (1f - abs(t) * 2f).coerceAtLeast(0f)
                translationX = -t * LABEL_DRIFT.toPx()
            },
        )
        incoming?.let { page ->
            BasicText(
                text = labelFor(page),
                style = resolvedStyle,
                modifier = Modifier.graphicsLayer {
                    val state = controller.state
                    val t = state?.t ?: 0f
                    alpha = ((abs(t) - 0.4f) / 0.6f).coerceIn(minimumValue = 0f, maximumValue = 1f)
                    translationX = ((state?.dir ?: 0) - t) * LABEL_DRIFT.toPx()
                },
            )
        }
    }
}
