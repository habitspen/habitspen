package com.habitspen.feature.settings.privacy

import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val devices = listOf(
    DeviceRow(id = "1", name = "Galaxy A01", isPhone = true, activeAgo = "just now", isThisOne = true),
    DeviceRow(id = "2", name = "Edge on Windows", isPhone = false, activeAgo = "2 hours ago", isThisOne = false),
)

private val events = listOf(
    EventRow(
        id = 3,
        kind = "sign_in",
        title = "Signed in",
        line = "Dec 25, 12:00 · Galaxy A01 · 203.0.113.9",
        isThisOne = true,
    ),
    EventRow(
        id = 2,
        kind = "sign_in_failed",
        title = "Failed sign-in attempt",
        line = "Dec 24, 09:12 · 198.51.100.4",
        isThisOne = false,
    ),
    EventRow(
        id = 1,
        kind = "password_changed",
        title = "Password changed",
        line = "Dec 20, 18:40 · Edge on Windows",
        isThisOne = false,
    ),
)

/** Pictures of an account's Privacy & security at 360×640 (`stage-e.md` §4, E7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class PrivacyScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val security = SecurityUiState(signInEmails = true, devices = Fetched.Have(devices))
    private val activity = ActivityUiState(card = Fetched.Have(events), hasMore = true)

    @Test
    public fun privacyPage() {
        rule.captureMatrix(baseName = "e7_privacy") {
            PrivacyContent(state = security, events = activity, onSecurity = {}, onActivity = {}, onBack = {})
        }
    }

    @Test
    public fun devicesCard() {
        rule.captureMatrix(baseName = "e7_devices") {
            DevicesSection(state = security, onEvent = {})
        }
    }

    @Test
    public fun activityCard() {
        rule.capture(name = "e7_activity") { ActivitySection(state = activity, onEvent = {}) }
    }

    @Test
    public fun activitySheet() {
        rule.capture(name = "e7_activity_sheet") {
            HpSheet(visible = true, onDismiss = {}) {
                ActivitySheet(state = ActivitySheetState(rows = events, isBusy = false), onEvent = {})
            }
        }
    }

    @Test
    public fun nothingToShow() {
        rule.capture(name = "e7_privacy_offline") {
            val failed = Fetched.Failed(message = "Offline", isOffline = true)
            PrivacyContent(
                state = SecurityUiState(devices = failed),
                events = ActivityUiState(card = failed),
                onSecurity = {},
                onActivity = {},
                onBack = {},
            )
        }
    }
}
