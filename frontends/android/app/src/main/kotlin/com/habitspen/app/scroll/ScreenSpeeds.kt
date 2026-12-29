package com.habitspen.app.scroll

import kotlin.math.abs

private const val REST_HZ = 60f
private const val LEAST_REST_HZ = 59f
internal const val MOST_REST_HZ = 62f
private const val MOST_HZ = 122f

/** A way the screen can run, as Android lists it. */
internal data class ScreenMode(val id: Int, val width: Int, val height: Int, val hz: Float)

/** What a window asks the screen for. [modeId] is 0 where only the rate can be asked for. */
internal data class Speed(val modeId: Int, val hz: Float)

/**
 * The speeds of this screen at its [current] size, slowest first (K26). The first is always about
 * 60 Hz: the speed of everything but scrolling.
 *
 * Samsung hides the 60 Hz mode while *Motion smoothness* is adaptive. The mode then has to stay 0,
 * or the rate asked for doesn't count.
 */
internal fun speedsOf(current: ScreenMode, modes: List<ScreenMode>): List<Speed> {
    val sameSize = modes.filter { it.width == current.width && it.height == current.height }
    val rest = sameSize
        .filter { it.hz in LEAST_REST_HZ..MOST_REST_HZ }
        .minByOrNull { abs(it.hz - REST_HZ) }
        ?.let { Speed(it.id, it.hz) }
        ?: Speed(modeId = 0, hz = REST_HZ)
    val faster = sameSize
        .filter { it.hz > MOST_REST_HZ && it.hz <= MOST_HZ }
        .sortedBy { it.hz }
        .map { Speed(it.id, it.hz) }
        .distinctBy { it.hz }
    return listOf(rest) + faster
}

/** The fastest of these speeds that is no faster than [limitHz]; without a limit the fastest of all. */
internal fun List<Speed>.fastestWithin(limitHz: Int?): Speed =
    lastOrNull { limitHz == null || it.hz <= limitHz + 1f } ?: first()

/** The speed below the one with [hz], or null at the slowest. */
internal fun List<Speed>.below(hz: Float): Speed? = lastOrNull { it.hz < hz }
