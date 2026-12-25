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

    private var isSecretShown = false
    private var isLockOn = false
    private var isInFront = true

    /**
     * A new access key is on the screen, or has left it (C45). The window is secure all that time,
     * not only from `onPause`: an Android 12 phone takes the recent-apps picture too early for that.
     */
    fun showsSecret(isShown: Boolean) {
        isSecretShown = isShown
        askForNoPicture(isLockOn || isShown)
        mark(isShown || (isLockOn && !isInFront))
    }

    /** The app is about to leave the front: [hides] while the lock is on. */
    fun onPause(hides: Boolean) {
        isLockOn = hides
        isInFront = false
        askForNoPicture(hides || isSecretShown)
        mark(hides || isSecretShown)
    }

    /** The app is in front again. */
    fun onResume(hides: Boolean) {
        isLockOn = hides
        isInFront = true
        askForNoPicture(hides || isSecretShown)
        mark(isSecretShown)
    }

    private fun mark(isSecure: Boolean) {
        if (isSecure) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun askForNoPicture(hides: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.setRecentsScreenshotEnabled(!hides)
    }
}
