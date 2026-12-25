package com.habitspen.feature.settings.lock

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.guest.GuestPrivacyPage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val SWITCH = "Lock with fingerprint"

/** **Fingerprint lock** on **Privacy & security** (stage-d.md §4.7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class LockSectionTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<LockEvent>()

    private fun show(state: LockUiState) {
        rule.compose.setContent {
            HpTheme { LockSection(state = state, onEvent = { events += it }) }
        }
    }

    @Test
    public fun `the off switch has the full touch area and a pale track`() {
        show(LockUiState())
        val switch = rule.compose.onNodeWithContentDescription(SWITCH)
        val track = switch.captureToImage().toPixelMap()
        assertEquals(0xffdfdfe5.toInt(), track[track.width * 3 / 4, track.height / 2].toArgb())
        switch.assertWidthIsEqualTo(60.dp).assertHeightIsEqualTo(48.dp)
    }

    @Test
    public fun `a tap on the switch asks to turn it on`() {
        show(LockUiState())

        rule.compose.onNodeWithText("Fingerprint lock").assertExists()
        rule.compose.onNodeWithText("Your phone’s PIN or pattern works too.").assertExists()
        rule.compose.onNodeWithContentDescription(SWITCH).assertIsOff().performClick()

        assertEquals(listOf<LockEvent>(LockEvent.Turn(true)), events)
    }

    @Test
    public fun `the switch is dead while Android's question is open`() {
        show(LockUiState(isOn = true, isAsking = true))

        rule.compose.onNodeWithContentDescription(SWITCH).assertIsOn().assertIsNotEnabled().performClick()

        assertEquals(emptyList<LockEvent>(), events)
    }

    @Test
    public fun `the page in every theme and in large text`() {
        rule.captureMatrix(baseName = "d4_privacy_lock") {
            GuestPrivacyPage(onBack = {}) {
                LockSection(state = LockUiState(isOn = true), onEvent = {}, modifier = Modifier.padding(bottom = 26.dp))
            }
        }
    }
}
