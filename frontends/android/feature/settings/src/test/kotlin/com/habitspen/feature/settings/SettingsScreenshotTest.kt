package com.habitspen.feature.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.FileProblem
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.about.AboutContent
import com.habitspen.feature.settings.about.LicenceText
import com.habitspen.feature.settings.about.LicenceTextPage
import com.habitspen.feature.settings.about.LicencesPage
import com.habitspen.feature.settings.appearance.AppearanceContent
import com.habitspen.feature.settings.appearance.AppearanceUiState
import com.habitspen.feature.settings.data.DataContent
import com.habitspen.feature.settings.data.DataUiState
import com.habitspen.feature.settings.data.ImportForm
import com.habitspen.feature.settings.data.ImportPreview
import com.habitspen.feature.settings.data.RestoreProblem
import com.habitspen.feature.settings.guest.GuestAccountPage
import com.habitspen.feature.settings.guest.GuestAiPage
import com.habitspen.feature.settings.guest.GuestPrivacyPage
import com.habitspen.feature.settings.index.SettingsIndex
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of Settings at 360×640: the tab, Appearance and Data in every theme (`stage-b.md §8`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SettingsScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private fun light(name: String, content: @Composable () -> Unit) {
        rule.capture(name = "c6_$name", content = content)
    }

    @Test
    public fun settingsTab() {
        rule.captureMatrix(baseName = "c6_settings_tab") {
            SettingsIndex(version = "5.0.0", onOpen = {}, onAccount = {}, bottomInset = 0.dp)
        }
    }

    @Test
    public fun appearance() {
        rule.captureMatrix(baseName = "c6_appearance") {
            AppearanceContent(state = AppearanceUiState(), onEvent = {}, onBack = {})
        }
    }

    @Test
    public fun dataAndSync() {
        rule.captureMatrix(baseName = "c6_data") {
            DataContent(state = DataUiState(), onEvent = {}, onBack = {}, onAccount = {})
        }
    }

    @Test
    public fun dataAfterARefusedRestore() {
        val state = DataUiState(problem = RestoreProblem.Refused(FileProblem.NotABackup))
        light("data_refused") { DataContent(state = state, onEvent = {}, onBack = {}, onAccount = {}) }
    }

    @Test
    public fun importSheet() {
        val preview = ImportPreview(
            label = "Loop Habit Tracker",
            routines = 0,
            habits = 12,
            checkIns = 2_480,
            journals = 0,
            journalEntries = 0,
            skippedRows = 3,
        )
        light("import_sheet") {
            HpSheet(visible = true, onDismiss = {}) { ImportForm(preview = preview, onEvent = {}) }
        }
    }

    @Test
    public fun account() {
        light("account") { GuestAccountPage(onBack = {}, onAccount = {}) }
    }

    @Test
    public fun privacy() {
        light("privacy") { GuestPrivacyPage(onBack = {}) }
    }

    @Test
    public fun ai() {
        light("ai") { GuestAiPage(onBack = {}, onAccount = {}) }
    }

    @Test
    public fun about() {
        light("about") { AboutContent(version = "5.0.0", onBack = {}, onLicences = {}, onLink = {}) }
    }

    @Test
    public fun licences() {
        light("licences") { LicencesPage(onBack = {}, onOpen = {}) }
    }

    @Test
    public fun licenceText() {
        light("licence_text") { LicenceTextPage(licence = LicenceText.OFL, onBack = {}) }
    }
}
