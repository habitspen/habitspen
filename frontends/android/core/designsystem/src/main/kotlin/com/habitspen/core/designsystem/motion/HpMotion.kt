package com.habitspen.core.designsystem.motion

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * The Habits Pen easing curves mirroring `HpCurves` in `frontends/mobile/lib/ui/hp_theme.dart`.
 * Control points above 1.0 (`Spring*`) genuinely overshoot.
 */
public object HpEasing {
    /** Bar/segment indicators, Clean/Slip knob, calendar, fill bar (`easeSlide`). */
    public val EaseSlide: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 0.8f, c = 0.25f, d = 1.0f)

    /** Icon tilt, check draw, Snap Card list rise (`easeTilt`). */
    public val EaseTilt: CubicBezierEasing = CubicBezierEasing(a = 0.22f, b = 0.8f, c = 0.24f, d = 1.0f)

    /** Create menu scale-in (`springSoft`). */
    public val SpringSoft: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.25f, c = 0.5f, d = 1.0f)

    /** Menu rows, streak roll, switch knob, resize badge pop (`spring`). */
    public val Spring: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.3f, c = 0.5f, d = 1.0f)

    /** FAB press & 135° plus rotation (`springStrong`). */
    public val SpringStrong: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.4f, c = 0.5f, d = 1.0f)

    /** Tick pop & flame ignite (`springTick`). */
    public val SpringTick: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.5f, c = 0.5f, d = 1.0f)

    /** Settings-icon knobs sliding ±7 dp (`springKnob`). */
    public val SpringKnob: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.6f, c = 0.5f, d = 1.0f)

    /** Tiles 2×2 squares pop, Stats bars rise (`springPop`). */
    public val SpringPop: CubicBezierEasing = CubicBezierEasing(a = 0.3f, b = 1.2f, c = 0.5f, d = 1.0f)

    /** Standard ease-out (`easeOut`). */
    public val EaseOut: CubicBezierEasing = CubicBezierEasing(a = 0.22f, b = 1.0f, c = 0.36f, d = 1.0f)

    /** Cover-flow carousel curve (`carousel`). */
    public val Carousel: CubicBezierEasing = CubicBezierEasing(a = 0.25f, b = 0.8f, c = 0.25f, d = 1.0f)

    /** Leaving copy curve (`easeIn`). */
    public val EaseIn: CubicBezierEasing = CubicBezierEasing(a = 0.4f, b = 0.0f, c = 1.0f, d = 1.0f)

    /** Bottom bar pill glide and tab colour fade (`navGlide`). */
    public val NavGlide: CubicBezierEasing = CubicBezierEasing(a = 0.25f, b = 0.1f, c = 0.25f, d = 1.0f)

    /** Flutter's own `Curves.easeOutCubic`: tab slide, launch logo and wordmark. */
    public val EaseOutCubic: CubicBezierEasing = CubicBezierEasing(a = 0.215f, b = 0.61f, c = 0.355f, d = 1.0f)

    /** Flutter's own `Curves.easeInOutCubic`: launch card fading away. */
    public val EaseInOutCubic: CubicBezierEasing = CubicBezierEasing(a = 0.645f, b = 0.045f, c = 0.355f, d = 1.0f)

    /** Flutter's own `Curves.easeOut`: a page fading in or out over another. */
    public val FlutterEaseOut: CubicBezierEasing = CubicBezierEasing(a = 0.0f, b = 0.0f, c = 0.58f, d = 1.0f)
}

/**
 * Three-level motion hierarchy matching Flutter `hpNoMotion` / `hpFadeDuration` (stage-b.md §6.1, SH-10).
 */
public enum class MotionLevel {
    /** Full animations, sliding, scaling, rolling numbers, and celebrations. */
    FULL,

    /** App's Reduce motion: 120 ms fades only; no sliding, scaling, counting, or celebrations. */
    FADES,

    /** Android's Remove animations (`TRANSITION_ANIMATION_SCALE == 0`): instant changes, 0 ms. */
    NONE,
}

/**
 * Resolves the active [MotionLevel] from the in-app [reduceMotion] toggle and Android's
 * `Settings.Global.TRANSITION_ANIMATION_SCALE` ([transitionScale]).
 */
public fun resolveMotionLevel(reduceMotion: Boolean, transitionScale: Float): MotionLevel = when {
    transitionScale <= 0f -> MotionLevel.NONE
    reduceMotion -> MotionLevel.FADES
    else -> MotionLevel.FULL
}

/**
 * Single source of animation durations and [FiniteAnimationSpec]s across the entire app
 * (02b F26, stage-b.md §6.1).
 */
@Immutable
public data class HpMotion(
    /** Current motion level. */
    val level: MotionLevel = MotionLevel.FULL,
) {
    /** True when all animations play normally. */
    public val isFull: Boolean
        get() = level == MotionLevel.FULL

    /** True when only short fades are permitted (Reduce motion). */
    public val isFadesOnly: Boolean
        get() = level == MotionLevel.FADES

    /** True when Android's Remove animations is active. */
    public val isNone: Boolean
        get() = level == MotionLevel.NONE

    /** True whenever spatial motion (slides, scales, counting, celebrations) is disabled. */
    public val disableMotion: Boolean
        get() = level != MotionLevel.FULL

    /** Duration for spatial movement; returns 0 unless [level] is [MotionLevel.FULL] (`hpDuration`). */
    public fun durationMillis(normalMs: Int): Int = if (level == MotionLevel.FULL) normalMs else 0

    /** Duration for pure opacity or colour fades (`hpFadeDuration`). */
    public fun fadeMillis(normalMs: Int): Int = when (level) {
        MotionLevel.FULL -> normalMs
        MotionLevel.FADES -> REDUCED_FADE_MS
        MotionLevel.NONE -> 0
    }

    /** Duration for theme or accent cross-dissolve (360 ms / 120 ms / 0 ms; SH-07). */
    public fun themeFadeMillis(): Int = fadeMillis(THEME_FADE_MS)

    /** Duration for cold-start logo settle (780 ms / 200 ms / 0 ms; SH-01). */
    public fun launchSettleMillis(): Int = when (level) {
        MotionLevel.FULL -> LAUNCH_SETTLE_MS
        MotionLevel.FADES -> LAUNCH_FADE_MS
        MotionLevel.NONE -> 0
    }

    /** Sliding animation spec (`HpEasing.EaseSlide`); snaps when motion is reduced or removed. */
    public fun <T> slide(
        durationMs: Int = DEFAULT_SLIDE_MS,
        easing: Easing = HpEasing.EaseSlide,
    ): FiniteAnimationSpec<T> = motionTween(durationMs, easing)

    /** Pure opacity/colour fade spec; stays 120 ms in [MotionLevel.FADES] and snaps in [MotionLevel.NONE]. */
    public fun <T> fade(durationMs: Int = DEFAULT_FADE_MS, easing: Easing = HpEasing.EaseOut): FiniteAnimationSpec<T> {
        val ms = fadeMillis(durationMs)
        return if (ms <= 0) snap() else tween(durationMillis = ms, easing = easing)
    }

    /** Cubic-bezier overshoot spec (`HpEasing.Spring`); snaps when motion is reduced or removed. */
    public fun <T> spring(
        durationMs: Int = DEFAULT_SPRING_MS,
        easing: Easing = HpEasing.Spring,
    ): FiniteAnimationSpec<T> = motionTween(durationMs, easing)

    /** From one end to the other and back, without an end: the swing of the Tiles in Edit layout. */
    public fun swing(durationMs: Int): InfiniteRepeatableSpec<Float> = infiniteRepeatable(
        animation = tween(durationMillis = durationMs, easing = LinearEasing),
        repeatMode = RepeatMode.Reverse,
    )

    /** One even turn after another, without an end: a spinner. */
    public fun turning(durationMs: Int): InfiniteRepeatableSpec<Float> = infiniteRepeatable(
        animation = tween(durationMillis = durationMs, easing = LinearEasing),
        repeatMode = RepeatMode.Restart,
    )

    /** Physics-based spring spec; snaps when motion is reduced or removed. */
    public fun <T> physicsSpring(
        dampingRatio: Float = DEFAULT_DAMPING_RATIO,
        stiffness: Float = DEFAULT_STIFFNESS,
        visibilityThreshold: T? = null,
    ): FiniteAnimationSpec<T> = if (level == MotionLevel.FULL) {
        spring(dampingRatio = dampingRatio, stiffness = stiffness, visibilityThreshold = visibilityThreshold)
    } else {
        snap()
    }

    /** General timed motion spec with optional [delayMs]; snaps when motion is reduced or removed. */
    public fun <T> motionTween(
        durationMs: Int,
        easing: Easing = HpEasing.EaseOut,
        delayMs: Int = 0,
    ): FiniteAnimationSpec<T> {
        val ms = durationMillis(durationMs)
        return if (ms <= 0) snap() else tween(durationMillis = ms, delayMillis = delayMs, easing = easing)
    }

    /**
     * Cold-start launch intro clock (780 ms Full / 200 ms Fades / snap None; SH-01). It runs evenly:
     * each part of the intro eases its own share of it.
     */
    public fun <T> launchFade(): FiniteAnimationSpec<T> {
        val ms = launchSettleMillis()
        return if (ms <= 0) snap() else tween(durationMillis = ms, easing = LinearEasing)
    }

    /** Bottom navigation pill glide spec (`HpEasing.NavGlide`). */
    public fun <T> navGlide(durationMs: Int = DEFAULT_SLIDE_MS): FiniteAnimationSpec<T> =
        motionTween(durationMs, HpEasing.NavGlide)

    /** Standard duration constants shared across controls and navigation. */
    public companion object {
        /** Fade duration used under in-app Reduce motion (`hpFadeDuration`). */
        public const val REDUCED_FADE_MS: Int = 120

        /** Default slide duration (tab tap, sheet rebound). */
        public const val DEFAULT_SLIDE_MS: Int = 240

        /** Default fade duration. */
        public const val DEFAULT_FADE_MS: Int = 220

        /** Default overshoot duration. */
        public const val DEFAULT_SPRING_MS: Int = 340

        /** Theme/accent cross-dissolve duration (SH-07). */
        public const val THEME_FADE_MS: Int = 360

        /** Cold-start logo settle duration (SH-01). */
        public const val LAUNCH_SETTLE_MS: Int = 780

        /** Cold-start fade duration under Reduce motion (SH-01). */
        public const val LAUNCH_FADE_MS: Int = 200

        private const val DEFAULT_DAMPING_RATIO: Float = 0.85f
        private const val DEFAULT_STIFFNESS: Float = 400f
    }
}

/**
 * Observes Android's `Settings.Global.TRANSITION_ANIMATION_SCALE` live and combines it with the
 * in-app [reduceMotion] setting to produce [HpMotion] (stage-b.md §6.1).
 */
@Composable
public fun rememberHpMotion(reduceMotion: Boolean): HpMotion {
    val context = LocalContext.current
    var transitionScale by remember(context) {
        mutableFloatStateOf(readTransitionAnimationScale(context))
    }
    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.TRANSITION_ANIMATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                transitionScale = readTransitionAnimationScale(context)
            }
        }
        try {
            resolver.registerContentObserver(uri, false, observer)
        } catch (_: SecurityException) {
            // Unreachable on standard Android devices; keep the last read scale.
        }
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }
    val level = resolveMotionLevel(reduceMotion = reduceMotion, transitionScale = transitionScale)
    return remember(level) { HpMotion(level) }
}

private fun readTransitionAnimationScale(context: android.content.Context): Float = Settings.Global.getFloat(
    context.contentResolver,
    Settings.Global.TRANSITION_ANIMATION_SCALE,
    1f,
)
