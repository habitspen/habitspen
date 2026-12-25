package com.habitspen.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.account.AccountContent
import com.habitspen.feature.settings.account.AccountForm
import com.habitspen.feature.settings.account.AccountFormContent
import com.habitspen.feature.settings.account.AccountUiState
import com.habitspen.feature.settings.data.AccountDataContent
import com.habitspen.feature.settings.data.DataUiState
import com.habitspen.feature.settings.data.SyncCardState
import com.habitspen.feature.settings.data.SyncDetail
import com.habitspen.feature.settings.data.SyncHeadline
import com.habitspen.feature.settings.index.IndexAccount
import com.habitspen.feature.settings.index.IndexUiState
import com.habitspen.feature.settings.index.SettingsIndex
import com.habitspen.feature.settings.index.SyncValue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of an account's Settings at 360×640 (`stage-e.md` §4, E6). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AccountScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val index = IndexUiState(
        account = IndexAccount(name = "Sam Reed", email = "sam@example.com"),
        sync = SyncValue.Waiting(3),
    )
    private val account = AccountUiState(name = "Sam Reed", email = "sam@example.com")
    private val card = SyncCardState(
        headline = SyncHeadline.Synced("2 minutes ago"),
        detail = SyncDetail.Waiting(changes = 0),
    )

    private fun sheet(name: String, form: AccountForm) {
        rule.capture(name = "e6_$name") {
            HpSheet(visible = true, onDismiss = {}) { AccountFormContent(form = form, onEvent = {}) }
        }
    }

    @Test
    public fun settingsTab() {
        rule.captureMatrix(baseName = "e6_settings_tab") {
            SettingsIndex(version = "5.0.0", onOpen = {}, onAccount = {}, bottomInset = 0.dp, index = index)
        }
    }

    @Test
    public fun accountPage() {
        rule.captureMatrix(baseName = "e6_account") { AccountPage() }
    }

    @Test
    public fun dataAndSync() {
        rule.captureMatrix(baseName = "e6_data") {
            AccountDataContent(state = DataUiState(), sync = card, onEvent = {}, onSync = {}, onBack = {})
        }
    }

    @Test
    public fun changeEmail() {
        sheet("change_email", AccountForm.Email(current = "sam@example.com", email = "sam reed"))
    }

    @Test
    public fun linkSent() {
        sheet("link_sent", AccountForm.Email(current = "sam@example.com", sentTo = "new@example.com"))
    }

    @Test
    public fun changePassword() {
        sheet("change_password", AccountForm.Password(new = "short", wasLeft = true))
    }

    @Test
    public fun deleteAccount() {
        sheet("delete_account", AccountForm.Delete(password = "secret-12"))
    }

    @Composable
    private fun AccountPage() {
        AccountContent(state = account, onEvent = {}, onSheet = {}, onBack = {})
    }
}
