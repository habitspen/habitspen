package com.habitspen.app

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs

private const val TARGET_REFRESH_HZ = 60f
private const val MIN_STEADY_HZ = 59f
private const val MAX_STEADY_HZ = 62f

/**
 * Keeps the window at a steady 60 Hz display mode matching the physical screen resolution,
 * porting Flutter's `setSteadyRefreshRate` (SH-14, C3, stage-b.md §6.1).
 *
 * When the vendor filters `supportedModes` to only the 90/120 Hz mode (e.g. Samsung One UI
 * adaptive mode), `preferredDisplayModeId` must stay `0` so `preferredRefreshRate = 60f` can
 * switch the display to 60 Hz instead of pinning the 90 Hz mode ID.
 *
 * Lives strictly in `:app` (HP10).
 */
internal object SteadyRefreshRate {

    fun apply(activity: Activity) {
        val window = activity.window ?: return
        val display = resolveDisplay(activity) ?: return
        val currentMode = display.mode ?: return
        val mode60 = pickSteady60HzMode(
            currentWidth = currentMode.physicalWidth,
            currentHeight = currentMode.physicalHeight,
            supportedModes = display.supportedModes.orEmpty(),
        )
        val wantModeId = mode60?.modeId ?: 0
        val wantRate = mode60?.refreshRate ?: TARGET_REFRESH_HZ
        val attrs = window.attributes
        if (attrs.preferredDisplayModeId != wantModeId || attrs.preferredRefreshRate != wantRate) {
            attrs.preferredDisplayModeId = wantModeId
            attrs.preferredRefreshRate = wantRate
            window.attributes = attrs
        }
    }

    private fun resolveDisplay(activity: Activity): Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display
    } else {
        // Reason: Activity.display was added in API 30; windowManager.defaultDisplay is the only fallback on API 26-29.
        @Suppress("DEPRECATION")
        activity.windowManager.defaultDisplay
    }

    private fun pickSteady60HzMode(
        currentWidth: Int,
        currentHeight: Int,
        supportedModes: Array<out Display.Mode>,
    ): Display.Mode? = supportedModes
        .filter { mode ->
            mode.physicalWidth == currentWidth &&
                mode.physicalHeight == currentHeight &&
                mode.refreshRate in MIN_STEADY_HZ..MAX_STEADY_HZ
        }
        .minByOrNull { abs(it.refreshRate - TARGET_REFRESH_HZ) }
}
