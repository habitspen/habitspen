package com.habitspen.app

import android.app.Activity
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** While a new access key is on the screen its picture isn't kept either (C45). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class SecretRecentsTest {

    private val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val privacy = RecentsPrivacy(activity)

    private val isSecure: Boolean
        get() = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    @Test
    public fun `while a key is on the screen the window is secure, lock or no lock`() {
        privacy.onResume(hides = false)
        privacy.showsSecret(true)
        assertEquals(true, isSecure)

        privacy.onPause(hides = false)
        privacy.onResume(hides = false)
        assertEquals(true, isSecure)

        privacy.showsSecret(false)
        assertEquals(false, isSecure)
    }

    @Test
    public fun `once the key is gone leaving is as before`() {
        privacy.showsSecret(true)
        privacy.showsSecret(false)

        privacy.onPause(hides = false)

        assertEquals(false, isSecure)
    }

    @Test
    public fun `a key that goes while the locked app is away leaves the picture hidden`() {
        privacy.showsSecret(true)
        privacy.onPause(hides = true)

        privacy.showsSecret(false)

        assertEquals(true, isSecure)
    }
}
