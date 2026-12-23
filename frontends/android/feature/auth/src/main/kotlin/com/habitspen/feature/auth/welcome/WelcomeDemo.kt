package com.habitspen.feature.auth.welcome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.hpTouchShadow

// The demonstration's moments, in milliseconds (`welcome_preview.dart`).
private const val CYCLE = 6000f
private const val GLIDE_FROM = 900f
private const val GLIDE_TO = 1850f
private const val FADED_IN = 1120f
private const val PRESS = 1900f
private const val PRESSED = 2010f
private const val RELEASE = 2080f
private const val RELEASED = 2230f
private const val DRIFT_FROM = 3400f
private const val DRIFT_TO = 4000f
private const val RIPPLE = 560f
private const val RIPPLE_ALPHA = 0.34f
private val FINGER = 38.dp

/** The finger's look at one moment of the demonstration. */
private class Finger(val away: Offset, val scale: Float, val alpha: Float, val press: Float)

private fun part(ms: Float, from: Float, to: Float, easing: Easing): Float = when {
    ms <= from -> 0f
    ms >= to -> 1f
    else -> easing.transform((ms - from) / (to - from))
}

/** Where the finger is, as a distance in dp from the circle it ticks; null while it isn't there. */
private fun fingerAt(ms: Float): Finger? = when {
    ms < GLIDE_FROM || ms > DRIFT_TO -> null

    ms < GLIDE_TO -> Finger(
        away = lerp(
            start = Offset(x = 72f, y = 92f),
            stop = Offset.Zero,
            fraction = part(ms, from = GLIDE_FROM, to = GLIDE_TO, easing = HpEasing.EaseOutCubic),
        ),
        scale = 1f,
        alpha = part(ms, from = GLIDE_FROM, to = FADED_IN, easing = EaseOut),
        press = 0f,
    )

    ms < DRIFT_FROM -> {
        val down = part(ms, from = PRESS, to = PRESSED, easing = EaseOut)
        val up = part(ms, from = RELEASE, to = RELEASED, easing = EaseOut)
        val press = if (ms < RELEASE) down else 1f - up
        Finger(away = Offset.Zero, scale = 1f - 0.22f * press, alpha = 1f, press = press)
    }

    else -> {
        val gone = part(ms, from = DRIFT_FROM, to = DRIFT_TO, easing = EaseInCubic)
        Finger(away = Offset(x = 48f, y = 62f) * gone, scale = 1f, alpha = 1f - gone, press = 0f)
    }
}

/**
 * The 6 s demonstration on Welcome: a finger comes, ticks *Read 10 pages*, and drifts away; then it
 * starts over. Everything follows from one clock, so it goes on where it was after a pause.
 */
@Stable
internal class WelcomeDemo {
    private val clock = Animatable(0f)
    private var stage: LayoutCoordinates? = null
    private var target: LayoutCoordinates? = null

    /** The demonstration is running; its finger shows only then. */
    var isPlaying: Boolean by mutableStateOf(false)
        private set

    /** The finger is down on the circle. */
    var isPressing: Boolean by mutableStateOf(false)
        private set

    val stageModifier: Modifier = Modifier.onPlaced { stage = it }

    /** On the circle that gets ticked: where it is, and the ripple under it. */
    fun Modifier.demoTarget(color: Color): Modifier = this
        .onPlaced { target = it }
        .drawBehind {
            val since = clock.value - PRESS
            if (!isPlaying || since !in 0f..RIPPLE) return@drawBehind
            val t = HpEasing.EaseOutCubic.transform(since / RIPPLE)
            drawCircle(
                color = color,
                radius = 20.dp.toPx() * (0.9f + 0.95f * t),
                alpha = RIPPLE_ALPHA * (1f - t),
            )
        }

    /** The middle of the circle on the stage, or null before it has a place. */
    private fun aim(): Offset? {
        val from = target?.takeIf { it.isAttached } ?: return null
        return stage?.takeIf { it.isAttached }?.localPositionOf(from, from.size.center.toOffset())
    }

    /** Plays until it is cancelled. [onDone] hears when the habit gets ticked and when it starts over. */
    suspend fun play(motion: HpMotion, onDone: (Boolean) -> Unit) {
        isPlaying = true
        try {
            while (true) {
                val left = (CYCLE - clock.value).toInt()
                var said = clock.value >= RELEASE
                clock.animateTo(
                    targetValue = CYCLE,
                    animationSpec = motion.motionTween(durationMs = left, easing = LinearEasing),
                ) {
                    isPressing = value in PRESS..<RELEASE
                    if (!said && value >= RELEASE) {
                        said = true
                        onDone(true)
                    }
                }
                clock.snapTo(0f)
                onDone(false)
            }
        } finally {
            isPlaying = false
            isPressing = false
        }
    }

    /** What the finger does now, and where. */
    @Composable
    fun Finger(modifier: Modifier = Modifier) {
        val colors = HpTheme.colors
        val fill = if (colors.isDark) HpColors.PureWhite else HpColors.ToastBackground
        Box(
            modifier = modifier
                .size(FINGER)
                .graphicsLayer {
                    val now = fingerAt(clock.value)
                    val at = aim()
                    alpha = if (now == null || at == null) 0f else now.alpha
                    if (now == null || at == null) return@graphicsLayer
                    translationX = at.x + now.away.x.dp.toPx() - size.width / 2f
                    translationY = at.y + now.away.y.dp.toPx() - size.height / 2f
                    scaleX = now.scale
                    scaleY = now.scale
                }
                .hpTouchShadow()
                .drawBehind {
                    val press = fingerAt(clock.value)?.press ?: 0f
                    val strength = if (colors.isDark) 0.28f + 0.22f * press else 0.32f + 0.24f * press
                    drawCircle(color = fill, alpha = strength)
                }
                .border(width = 2.dp, color = HpColors.PureWhite.copy(alpha = 0.92f), shape = CircleShape),
        )
    }
}

/**
 * The demonstration of [state]'s preview. It plays while Welcome is in front, until the person ticks
 * something or starts; under Reduce motion and without animations it doesn't.
 */
@Composable
internal fun rememberWelcomeDemo(state: WelcomeUiState, onEvent: (WelcomeEvent) -> Unit): WelcomeDemo {
    val motion = HpTheme.motion
    val demo = remember { WelcomeDemo() }
    val latest by rememberUpdatedState(onEvent)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val plays = motion.isFull &&
        lifecycle.isAtLeast(Lifecycle.State.RESUMED) &&
        !state.isTakenOver &&
        !state.isStarting
    LaunchedEffect(plays) {
        if (plays) demo.play(motion) { latest(WelcomeEvent.DemoPlayed(readDone = it)) }
    }
    return demo
}
