package com.habitspen.app.scroll

import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.FrameMetrics
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.Window
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource

private const val LOOK_AGAIN_MS = 200L

/**
 * Runs the screen at its full speed while a page scrolls and at 60 Hz otherwise (SH-14, K26). On a
 * phone that can't keep up it scrolls one step slower from then on: 120, 90, 60.
 *
 * It sees every touch of the window and every page that scrolls in it, so no list has to know of it.
 * Lives strictly in `:app` (HP10).
 *
 * @param onSlower the speed this phone was found to keep up with, to be kept.
 */
internal class ScrollRefreshRate(private val activity: Activity, private val onSlower: (Int) -> Unit) {
    private val watch = ScrollWatch(ViewConfiguration.get(activity).scaledTouchSlop.toFloat())
    private val judge = ScrollJudge()
    private val handler = Handler(Looper.getMainLooper())
    private var isFast = false
    private var fastHz = 0f

    /** The speed not to go beyond, or null. */
    var limitHz: Int? = null

    /** Belongs around the whole app: every page that moves up or down tells it. */
    val scrolls = object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (consumed.y != 0f) onScrolled()
            return Offset.Zero
        }
    }

    private val pictures = Window.OnFrameMetricsAvailableListener { _, metrics, _ ->
        if (isFast && metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 0L) judge.onPicture(timesOf(metrics), fastHz)
    }

    private val lookAgain = object : Runnable {
        override fun run() {
            if (watch.isScrolling(SystemClock.uptimeMillis())) {
                handler.postDelayed(this, LOOK_AGAIN_MS)
            } else {
                slowDown()
            }
        }
    }

    /** At the start and whenever the app is in front again: Android may have forgotten the wish. */
    fun apply() {
        val speeds = speeds() ?: return
        ask(if (isFast) speeds.fastestWithin(limitHz) else speeds.first())
    }

    fun onTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> watch.onDown(x = event.x, y = event.y)
            MotionEvent.ACTION_MOVE -> watch.onMove(x = event.x, y = event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> watch.onUp(event.eventTime)
        }
        if (!isFast && watch.isScrolling(SystemClock.uptimeMillis())) speedUp()
    }

    private fun onScrolled() {
        watch.onScrolled(SystemClock.uptimeMillis())
        if (!isFast) speedUp()
    }

    /** The app isn't seen any more. */
    fun stop() {
        handler.removeCallbacks(lookAgain)
        watch.onUp(SystemClock.uptimeMillis())
        if (isFast) slowDown()
    }

    private fun speedUp() {
        val fast = speeds()?.fastestWithin(limitHz) ?: return
        isFast = true
        fastHz = fast.hz
        handler.postDelayed(lookAgain, LOOK_AGAIN_MS)
        // Nothing to change and nothing to judge on a screen that has no faster speed.
        if (fast.hz <= MOST_REST_HZ) return
        ask(fast)
        activity.window.addOnFrameMetricsAvailableListener(pictures, handler)
    }

    private fun slowDown() {
        isFast = false
        if (fastHz <= MOST_REST_HZ) return
        activity.window.removeOnFrameMetricsAvailableListener(pictures)
        val speeds = speeds() ?: return
        ask(speeds.first())
        if (judge.onScrollEnd()) speeds.below(fastHz)?.let(::keepTo)
    }

    private fun keepTo(slower: Speed) {
        limitHz = slower.hz.toInt()
        onSlower(slower.hz.toInt())
    }

    private fun ask(speed: Speed) {
        val attributes = activity.window.attributes
        if (attributes.preferredDisplayModeId == speed.modeId && attributes.preferredRefreshRate == speed.hz) return
        attributes.preferredDisplayModeId = speed.modeId
        attributes.preferredRefreshRate = speed.hz
        activity.window.attributes = attributes
    }

    private fun speeds(): List<Speed>? {
        val display = display() ?: return null
        val current = display.mode ?: return null
        return speedsOf(current.toScreenMode(), display.supportedModes.orEmpty().map { it.toScreenMode() })
    }

    private fun display(): Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display
    } else {
        // Reason: Activity.display was added in API 30; windowManager.defaultDisplay is the only fallback on API 26-29.
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay
    }
}

private fun Display.Mode.toScreenMode() =
    ScreenMode(id = modeId, width = physicalWidth, height = physicalHeight, hz = refreshRate)

private fun timesOf(metrics: FrameMetrics): PictureTimes {
    val handover = metrics.getMetric(FrameMetrics.SYNC_DURATION)
    return PictureTimes(
        app = metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
            metrics.getMetric(FrameMetrics.ANIMATION_DURATION) +
            metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
            metrics.getMetric(FrameMetrics.DRAW_DURATION) + handover,
        renderer = handover + metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),
        // Android 12 and later say what the graphics chip needed.
        graphics = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            metrics.getMetric(FrameMetrics.GPU_DURATION)
        } else {
            0L
        },
    )
}
