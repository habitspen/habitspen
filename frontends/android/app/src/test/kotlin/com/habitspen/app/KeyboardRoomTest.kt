package com.habitspen.app

import android.content.ComponentName
import android.content.Context
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Pages make room for the keyboard themselves, so Android must not push the window up as well. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class KeyboardRoomTest {

    // Reason: the way round it in code only starts with Android 11; the manifest still needs the old word.
    @Suppress("DEPRECATION")
    @Test
    public fun `Android leaves the room for the keyboard to the page`() {
        val context: Context = RuntimeEnvironment.getApplication()
        val activity = ComponentName(context, MainActivity::class.java)
        val mode = context.packageManager.getActivityInfo(activity, 0).softInputMode

        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            mode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST,
        )
    }
}
