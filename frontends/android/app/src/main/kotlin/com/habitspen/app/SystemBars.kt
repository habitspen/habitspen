package com.habitspen.app

import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge

private const val NO_SCRIM = 0

/**
 * The clock, the icons and Android's buttons, drawn for the app's theme and not for the phone's
 * dark mode. With three buttons Android keeps them on a veil, as behind today's app.
 *
 * Android's edge-to-edge helper remembers the styles of its first call and uses them again when
 * it rebuilds the window under an open app (a change of the navigation style). So a style never
 * names light or dark: it asks [isDark] each time.
 */
internal class SystemBars(private val activity: ComponentActivity, private val isDark: () -> Boolean) {

    fun apply() {
        // Only the question is kept, not this object: the helper outlives the activity.
        val dark = isDark
        val style = SystemBarStyle.auto(NO_SCRIM, NO_SCRIM) { dark() }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }
}
