package com.habitspen.app.scroll

import kotlin.math.abs

private const val LINGER_MS = 1_000L

/**
 * Whether the app is scrolling. A finger that has moved up or down half as far as a scroll needs
 * counts already, so the screen is at its speed when the page starts to move. A tap and a swipe to
 * the side never count.
 */
internal class ScrollWatch(private val touchSlop: Float) {
    private var downX = 0f
    private var downY = 0f
    private var isDown = false
    private var isMovingUpOrDown = false
    private var lastScrollMs: Long? = null

    fun onDown(x: Float, y: Float) {
        downX = x
        downY = y
        isDown = true
        isMovingUpOrDown = false
    }

    fun onMove(x: Float, y: Float) {
        val across = abs(x - downX)
        val along = abs(y - downY)
        if (isDown && along > touchSlop / 2 && along > across) isMovingUpOrDown = true
    }

    /** Pulling at the end of a page moves nothing, but the next pull comes soon. */
    fun onUp(nowMs: Long) {
        if (isMovingUpOrDown) lastScrollMs = nowMs
        isDown = false
        isMovingUpOrDown = false
    }

    /** A page moved, under the finger or gliding on. */
    fun onScrolled(nowMs: Long) {
        lastScrollMs = nowMs
    }

    /** Also for a second after the last movement: people scroll on. */
    fun isScrolling(nowMs: Long): Boolean {
        val last = lastScrollMs
        return isMovingUpOrDown || (last != null && nowMs - last < LINGER_MS)
    }
}
