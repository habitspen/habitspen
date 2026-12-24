package com.habitspen.feature.journal.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** S3 on the Journal: a change composes the row it touches, and no other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalRecompositionTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var state by mutableStateOf(journalSample)
    private val composed = mutableListOf<String>()
    private val onEvent: (JournalEvent) -> Unit = {}
    private val actions = JournalActions(onWrite = {})

    private fun show() {
        rule.compose.setContent {
            CompositionLocalProvider(LocalEntryProbe provides { composed += it }) {
                HpTheme {
                    JournalContent(state = state, onEvent = onEvent, actions = actions, bottomInset = 0.dp)
                }
            }
        }
        rule.compose.waitForIdle()
        composed.clear()
    }

    private fun change(to: JournalUiState): List<String> {
        state = to
        rule.compose.waitForIdle()
        return composed.toList().also { composed.clear() }
    }

    @Test
    public fun typingInTheEditorOrOpeningASheetComposesNoRow() {
        show()

        assertEquals(emptyList<String>(), change(state.copy(sheet = JournalSheet.Editor(journalEditor))))
        val typed = JournalSheet.Editor(journalEditor.copy(name = "Works"))
        assertEquals(emptyList<String>(), change(state.copy(sheet = typed)))
    }

    @Test
    public fun aStateBuiltAgainFromTheSameEntriesComposesNothing() {
        show()

        val again = state.copy(days = state.days.map { it.copy(entries = it.entries.map(EntryCard::copy)) })

        assertEquals(emptyList<String>(), change(again))
    }

    @Test
    public fun oneChangedEntryComposesOneRow() {
        show()
        val day = state.days.first()
        val edited = day.entries.first().copy(title = "A better morning")

        val changed = state.copy(
            days = listOf(day.copy(entries = listOf(edited) + day.entries.drop(1))) + state.days.drop(1),
        )

        assertEquals(listOf("a"), change(changed))
    }
}
