package com.habitspen.feature.settings.ai

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.habitspen.core.data.AiRight
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.onAccountPhone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * **New access key**: the key is shown once, is never saved by Android, and is marked as a secret
 * when copied (ST-07, C45).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class NewKeyTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    @Test
    public fun `it needs a name, and starts with the first two switches on`() {
        onAccountPhone {
            val model = NewKeyViewModel(store)
            val state = watch(model.state)
            model.onEvent(NewKeyEvent.Open)
            assertEquals(setOf(AiRight.LOG_HABITS, AiRight.WRITE_HABITS), state.value.form?.rights)

            model.onEvent(NewKeyEvent.Named("   "))
            assertEquals(false, state.value.form?.canCreate)
            model.onEvent(NewKeyEvent.Create)
            settle()

            assertTrue(account.rights.isEmpty())
        }
    }

    @Test
    public fun `the key comes once and is gone when the sheet closes`() {
        onAccountPhone {
            val model = NewKeyViewModel(store)
            val state = watch(model.state)
            model.onEvent(NewKeyEvent.Open)
            model.onEvent(NewKeyEvent.Named(" Laptop "))
            model.onEvent(NewKeyEvent.Turn(AiRight.READ_JOURNAL, isOn = true))
            model.onEvent(NewKeyEvent.Turn(AiRight.WRITE_HABITS, isOn = false))
            model.onEvent(NewKeyEvent.Create)
            settle()

            assertEquals("hp_pat_secret-1", state.value.form?.made?.secret)
            assertEquals(setOf(AiRight.LOG_HABITS, AiRight.READ_JOURNAL), account.rights.getValue("Laptop"))
            assertFalse(state.value.toString().contains("hp_pat_secret-1"))

            model.onEvent(NewKeyEvent.Close)
            assertNull(state.value.form)
            model.onEvent(NewKeyEvent.Open)
            assertNull(state.value.form?.made)
        }
    }

    @Test
    public fun `the key that was made goes to the top of the list, once`() {
        onAccountPhone {
            twoConnections()
            val maker = NewKeyViewModel(store)
            val made = watch(maker.state)
            val model = AiViewModel(store, clock)
            val state = watch(model.state)
            maker.onEvent(NewKeyEvent.Open)
            maker.onEvent(NewKeyEvent.Named("Phone"))
            maker.onEvent(NewKeyEvent.Create)
            settle()
            val connection = requireNotNull(made.value.form?.made).connection

            model.onEvent(AiEvent.Made(connection))
            model.onEvent(AiEvent.Made(connection))

            val rows = (state.value.connections as com.habitspen.feature.settings.privacy.Fetched.Have).value
            assertEquals(listOf("Phone", "Laptop key", "Claude"), rows.map { it.name })
        }
    }

    @Test
    public fun `refused, the sheet keeps the name and says why`() {
        onAccountPhone {
            val model = NewKeyViewModel(store)
            val state = watch(model.state)
            model.onEvent(NewKeyEvent.Open)
            model.onEvent(NewKeyEvent.Named("Laptop"))
            server.online = false

            model.onEvent(NewKeyEvent.Create)
            settle()

            assertEquals("Laptop", state.value.form?.name)
            assertTrue(state.value.form?.problem.orEmpty().isNotEmpty())
            assertNull(state.value.form?.made)
        }
    }

    @Test
    public fun `while it is made the sheet can't be closed`() {
        val events = mutableListOf<NewKeyEvent>()
        val form = NewKeyForm(name = "Laptop", isBusy = true)
        rule.compose.setContent { HpTheme { NewKeySheet(form = form, onEvent = { events += it }, onCopy = {}) } }

        rule.compose.onNodeWithContentDescription("Close").assertIsNotEnabled()
        rule.compose.onNodeWithText("Creating…").assertIsNotEnabled()
    }

    @Test
    public fun `the key is shown with copy and Done, and Android saves none of it`() {
        val registry = SaveableStateRegistry(restoredValues = null, canBeSaved = { true })
        val copied = mutableListOf<String>()
        val events = mutableListOf<NewKeyEvent>()
        val made = MadeKey(connection = sampleConnection(), secret = "hp_pat_on_screen")
        rule.compose.setContent {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                HpTheme {
                    NewKeySheet(
                        form = NewKeyForm(name = "Laptop", made = made),
                        onEvent = { events += it },
                        onCopy = { copied += it },
                    )
                }
            }
        }

        rule.compose.onNodeWithText("Save your access key").assertExists()
        rule.compose.onNodeWithText("Key created for Laptop. Save this key now — you won’t be able to see it again.")
            .assertExists()
        rule.compose.onNodeWithText("hp_pat_on_screen").assertExists()
        rule.compose.onNodeWithText("Copy key").performScrollTo().performClick()
        rule.compose.onNodeWithText("Done").performScrollTo().performClick()

        assertEquals(listOf("hp_pat_on_screen"), copied)
        assertEquals(listOf<NewKeyEvent>(NewKeyEvent.Close), events)
        assertFalse(registry.performSave().toString().contains("hp_pat_on_screen"))
    }

    @Test
    public fun `typing a name hands it on`() {
        val events = mutableListOf<NewKeyEvent>()
        rule.compose.setContent {
            HpTheme {
                NewKeySheet(
                    form = NewKeyForm(),
                    onEvent = { events += it },
                    onCopy = {},
                )
            }
        }

        rule.compose.onNode(hasSetTextAction()).performTextInput("Desk")
        rule.compose.waitForIdle()

        assertEquals(NewKeyEvent.Named("Desk"), events.last())
    }

    @Test
    public fun `a copied key is marked so that Android doesn't show it`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        context.copy("hp_pat_copied", isSecret = true)

        val clip = requireNotNull(context.getSystemService(ClipboardManager::class.java).primaryClip)
        assertEquals("hp_pat_copied", clip.getItemAt(0).text.toString())
        assertTrue(clip.description.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
    }

    private fun sampleConnection() = com.habitspen.core.data.AiConnection(
        id = "1",
        isApp = false,
        name = "Laptop",
        keyStart = "hp_pat_on",
        rights = emptySet(),
        createdAt = java.time.Instant.EPOCH,
        lastUsedAt = null,
    )
}
