package com.habitspen.feature.settings.data

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.data.FileProblem
import com.habitspen.core.data.ImportMode
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.MissingData
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The words of the import sheet and of a refused file (DA-01, 04b §5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ImportSheetTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<DataEvent>()

    private val preview = ImportPreview(
        label = "Habits CSV",
        routines = 1,
        habits = 2,
        checkIns = 1_200,
        journals = 0,
        journalEntries = 0,
        skippedRows = 2,
    )

    private fun show(content: @Composable () -> Unit) {
        rule.compose.setContent { HpTheme { content() } }
    }

    private fun shows(words: String) {
        rule.compose.onNodeWithText(words).assertExists()
    }

    @Test
    public fun `what the file holds, and the two ways to take it in`() {
        show { ImportForm(preview = preview, onEvent = { events += it }) }

        shows("Import Habits CSV")
        shows("1 routine · 2 habits · 1,200 check-ins · 0 journals · 0 journal entries")
        shows("2 row(s) skipped due to missing or invalid fields.")
        shows("Keeps your existing habits, logs, and journal entries and adds the imported items.")
        rule.compose.onNodeWithText("Replace all").performClick()
        rule.compose.onNodeWithText("Import").performClick()
        rule.compose.onNodeWithText("Cancel").performClick()
        val expected = listOf(
            DataEvent.ChooseMode(ImportMode.REPLACE_ALL),
            DataEvent.ConfirmImport,
            DataEvent.CancelImport,
        )
        assertEquals(expected, events)
    }

    @Test
    public fun `before replacing it asks again`() {
        show { ImportForm(preview = preview.copy(mode = ImportMode.REPLACE_ALL, isConfirming = true), onEvent = {}) }

        shows("Erases your current habits, logs, and journal entries and replaces them with this file.")
        shows("Tap \"Confirm replace\" to permanently overwrite your current data.")
        shows("Confirm replace")
    }

    @Test
    public fun `while it imports nothing can be tapped`() {
        show { ImportForm(preview = preview.copy(isImporting = true), onEvent = { events += it }) }

        rule.compose.onNodeWithText("Importing…").assertIsNotEnabled()
        rule.compose.onNodeWithText("Cancel").assertIsNotEnabled()
    }

    @Test
    public fun `a failed import stays in the sheet`() {
        show { ImportForm(preview = preview.copy(error = ImportError.Failed), onEvent = {}) }

        shows("Couldn't import the file. Nothing on this phone changed.")
    }

    @Test
    public fun `every reason a file is refused has its sentence`() {
        val said = mutableListOf<String>()
        val reasons = listOf(
            FileProblem.NotABackup,
            FileProblem.SourceFailed,
            FileProblem.Unreadable,
            FileProblem.NotCheckmarks,
            FileProblem.NoCheckmarksInZip,
            FileProblem.UnknownColumns,
            FileProblem.TooMany(max = 365_000, what = CountedThing.CHECK_INS),
            FileProblem.NoRoom(neededMb = 61),
        ) + MissingData.entries.map { FileProblem.NoData(it) }
        show { reasons.forEach { said += fileProblemText(it) } }
        rule.compose.waitForIdle()

        assertEquals(reasons.size, said.distinct().size)
        assertEquals(
            "This file holds more than 365,000 check-ins, so it can't be imported.",
            said[6],
        )
        assertEquals("Your phone needs about 61 MB of free space to open this file.", said[7])
    }
}
