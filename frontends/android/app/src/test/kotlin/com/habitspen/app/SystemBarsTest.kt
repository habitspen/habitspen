package com.habitspen.app

import androidx.activity.ComponentActivity
import androidx.core.view.WindowInsetsControllerCompat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The bars at the screen's edges follow the app's theme (SH-05), also on a phone in dark mode. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "night")
public class SystemBarsTest {

    private val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
    private val window = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
    private var isDark = false
    private val bars = SystemBars(activity) { isDark }

    private val drawnForLight: Boolean
        get() = window.isAppearanceLightStatusBars && window.isAppearanceLightNavigationBars

    /** What Android does to a window it has rebuilt: it hands the views the settings again. */
    private fun rebuild() {
        activity.window.decorView.dispatchConfigurationChanged(activity.resources.configuration)
    }

    @Test
    public fun `a light theme gets dark icons and a dark theme light ones`() {
        bars.apply()
        assertTrue(drawnForLight)

        isDark = true
        bars.apply()
        assertFalse(drawnForLight)
    }

    @Test
    public fun `a rebuilt window is drawn for the theme of that moment, not of the first call`() {
        bars.apply()
        rebuild()
        assertTrue(drawnForLight)

        isDark = true
        bars.apply()
        rebuild()
        assertFalse(drawnForLight)
    }
}
