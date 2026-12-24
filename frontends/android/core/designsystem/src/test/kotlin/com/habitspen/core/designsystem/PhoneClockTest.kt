package com.habitspen.core.designsystem

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.controls.HpTimeStepper
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Times follow the phone's 12 or 24 hours at once: Android rebuilds no screen when that changes. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class PhoneClockTest {

    @get:Rule
    public val compose: ComposeContentTestRule = createComposeRule()

    @Test
    public fun aTimeIsWrittenAgainWhenThePhoneChanges() {
        writeTimesIn("12")
        compose.setContent {
            HpTheme {
                Column {
                    HpTimeStepper(minutesOfDay = 19 * 60 + 30, onChange = {})
                    // The app has a theme inside its theme while colours dissolve.
                    HpTheme { BasicText(if (HpTheme.is24Hour) "inner 24" else "inner 12") }
                }
            }
        }
        compose.onNodeWithText("7:30 PM").assertIsDisplayed()
        compose.onNodeWithText("inner 12").assertIsDisplayed()

        writeTimesIn("24")
        compose.waitForIdle()

        compose.onNodeWithText("19:30").assertIsDisplayed()
        compose.onNodeWithText("inner 24").assertIsDisplayed()
    }

    private fun writeTimesIn(hours: String) {
        val resolver: ContentResolver = RuntimeEnvironment.getApplication().contentResolver
        Settings.System.putString(resolver, Settings.System.TIME_12_24, hours)
        resolver.notifyChange(Settings.System.getUriFor(Settings.System.TIME_12_24), null)
    }
}
