package com.habitspen.app

import android.app.Activity
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The window is marked secure only while a locked-up app isn't in front (stage-d.md §4.6). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class RecentsPrivacyTest {

    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val privacy = RecentsPrivacy(activity)

    private val isSecure: Boolean
        get() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    public fun `with the lock on, leaving hides the picture and coming back allows screenshots again`() {
        privacy.onResume(hides = true)
        assertEquals(false, isSecure)

        privacy.onPause(hides = true)
        assertEquals(true, isSecure)

        privacy.onResume(hides = true)
        assertEquals(false, isSecure)
    }

    @Test
    public fun `with the lock off the window is never marked`() {
        privacy.onPause(hides = false)

        assertEquals(false, isSecure)
    }

    @Test
    public fun `turning the lock off takes the mark away`() {
        privacy.onPause(hides = true)

        privacy.onResume(hides = false)

        assertEquals(false, isSecure)
    }
}
