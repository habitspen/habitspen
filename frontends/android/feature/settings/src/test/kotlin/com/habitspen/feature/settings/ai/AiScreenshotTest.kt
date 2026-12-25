package com.habitspen.feature.settings.ai

import com.habitspen.core.data.AiConnection
import com.habitspen.core.data.AiRight
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.privacy.Fetched
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant

/** Pictures of an account's AI & MCP at 360×640 (`stage-e.md` §4, E8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class AiScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val state = AiUiState(connections = Fetched.Have(listOf(claude)))

    @Test
    public fun aiPage() {
        rule.captureMatrix(baseName = "e8_ai") {
            AiContent(state = state, onEvent = {}, onNewKey = {}, onCopyUrl = {}, onBack = {})
        }
    }

    @Test
    public fun connectedApps() {
        rule.captureMatrix(baseName = "e8_connections") {
            ConnectionsSection(state = state, onEvent = {}, onNewKey = {})
        }
    }

    @Test
    public fun newKey() {
        sheet(name = "e8_new_key", form = NewKeyForm(name = "Claude Desktop"))
    }

    @Test
    public fun keyMade() {
        val connection = AiConnection(
            id = "1",
            isApp = false,
            name = "Claude Desktop",
            keyStart = "hp_pat_ab",
            rights = setOf(AiRight.LOG_HABITS),
            createdAt = Instant.EPOCH,
            lastUsedAt = null,
        )
        val made = MadeKey(connection = connection, secret = "hp_pat_abcdefghijklmnopqrstuvwxyz0123456789")
        sheet(name = "e8_key_made", form = NewKeyForm(made = made))
    }

    @Test
    public fun revoke() {
        rule.capture(name = "e8_revoke") { RevokeCard(row = claude, onEvent = {}) }
    }

    private fun sheet(name: String, form: NewKeyForm) {
        rule.capture(name = name) {
            HpSheet(visible = true, onDismiss = {}) { NewKeySheet(form = form, onEvent = {}, onCopy = {}) }
        }
    }
}
