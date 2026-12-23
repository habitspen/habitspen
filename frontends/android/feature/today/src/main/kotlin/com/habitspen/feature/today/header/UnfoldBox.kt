package com.habitspen.feature.today.header

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val UNFOLD_MS = 400
private const val APPEAR_DELAY_MS = 60
private const val APPEAR_MS = 300

/** Whether the month calendar is open, and how far the change of height has come. */
@Stable
internal class Unfold(isOpen: Boolean, private val scope: CoroutineScope) {
    var isOpen: Boolean by mutableStateOf(isOpen)
        private set

    private var clock by mutableFloatStateOf(UNFOLD_MS.toFloat())
    private var from = 0
    private var drawn = 0
    private var running: Job? = null

    /** 0 to 1: how much of the calendar is there. */
    fun appeared(): Float = HpEasing.EaseSlide.transform(
        ((clock - APPEAR_DELAY_MS) / APPEAR_MS).coerceIn(minimumValue = 0f, maximumValue = 1f),
    )

    fun toggle(motion: HpMotion) {
        running?.cancel()
        from = drawn
        isOpen = !isOpen
        if (!motion.isFull) {
            clock = UNFOLD_MS.toFloat()
            return
        }
        clock = 0f
        running = scope.launch {
            animate(
                initialValue = 0f,
                targetValue = UNFOLD_MS.toFloat(),
                animationSpec = motion.motionTween(UNFOLD_MS, easing = LinearEasing),
            ) { value, _ -> clock = value }
        }
    }

    /** The height to draw for content of [height]. */
    fun heightFor(height: Int): Int {
        val share = HpEasing.EaseSlide.transform(clock / UNFOLD_MS)
        drawn = if (share >= 1f) height else (from + (height - from) * share).roundToInt()
        return drawn
    }
}

@Composable
internal fun rememberUnfold(): Unfold {
    val scope = rememberCoroutineScope()
    var wasOpen by rememberSaveable { mutableStateOf(false) }
    val unfold = remember(scope) { Unfold(isOpen = wasOpen, scope = scope) }
    SideEffect { wasOpen = unfold.isOpen }
    return unfold
}

/** The week strip that unfolds into the month calendar (`HpHeightReveal`). */
@Composable
internal fun UnfoldBox(unfold: Unfold, strip: @Composable () -> Unit, calendar: @Composable () -> Unit) {
    val motion = HpTheme.motion
    Box(
        modifier = Modifier
            .clipToBounds()
            .layout { measurable, constraints ->
                val content = measurable.measure(constraints)
                layout(width = content.width, height = unfold.heightFor(content.height)) { content.place(x = 0, y = 0) }
            },
    ) {
        if (unfold.isOpen) {
            Box(
                modifier = Modifier.graphicsLayer {
                    val shown = if (motion.isFull) unfold.appeared() else 1f
                    alpha = shown
                    translationY = 8.dp.toPx() * (1f - shown)
                },
            ) { calendar() }
        } else {
            strip()
        }
    }
}
