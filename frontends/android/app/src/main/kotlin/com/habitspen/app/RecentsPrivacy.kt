package com.habitspen.app

import android.app.Activity
import android.os.Build
import android.view.WindowManager

/**
 * Keeps the app's picture out of the recent apps while App Lock is on (stage-d.md §4.6).
 *
 * Android 13 and newer is told not to take that picture at all. Every version also marks the window
 * secure while the app isn't in front, so screenshots stay possible while it is.
 */
internal class RecentsPrivacy(private val activity: Activity) {

    /** The app is about to leave the front: [hides] while the lock is on. */
    fun onPause(hides: Boolean) {
        askForNoPicture(hides)
        if (hides) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    /** The app is in front again. */
    fun onResume(hides: Boolean) {
        askForNoPicture(hides)
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun askForNoPicture(hides: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(!hides)
    }
}
