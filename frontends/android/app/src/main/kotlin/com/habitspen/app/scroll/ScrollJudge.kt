package com.habitspen.app.scroll

private const val NANOS_PER_SECOND = 1_000_000_000f

/** Shorter scrolls say nothing. */
private const val LEAST_PICTURES = 30

/** The app has just started: its code isn't warm, and every page is drawn for the first time. */
private const val WARM_UP_SCROLLS = 5
private const val POOR_SHARE = 0.15f
private const val POOR_IN_A_ROW = 3

/**
 * How long one picture took, in nanoseconds. The three work on successive pictures at the same time,
 * so the screen keeps its speed as long as none of them alone needs longer than one refresh.
 */
internal data class PictureTimes(val app: Long, val renderer: Long, val graphics: Long) {
    val longest: Long
        get() = maxOf(a = app, b = renderer, c = graphics)
}

/**
 * Notices that this phone can't keep up with the speed its screen scrolls at (K26). An even 60
 * pictures look smoother than 120 of which many come late.
 */
internal class ScrollJudge {
    private var seen = 0
    private var late = 0
    private var scrolls = 0
    private var poorInARow = 0

    fun onPicture(times: PictureTimes, hz: Float) {
        seen++
        if (times.longest > NANOS_PER_SECOND / hz) late++
    }

    /** Ends a scroll. True when the phone should scroll one step slower from now on. */
    fun onScrollEnd(): Boolean {
        val pictures = seen
        val isPoor = late > pictures * POOR_SHARE
        seen = 0
        late = 0
        if (pictures < LEAST_PICTURES) return false
        scrolls++
        poorInARow = if (isPoor && scrolls > WARM_UP_SCROLLS) poorInARow + 1 else 0
        val isTooFast = poorInARow == POOR_IN_A_ROW
        if (isTooFast) poorInARow = 0
        return isTooFast
    }
}
