package com.habitspen.feature.journal.tab

import androidx.compose.ui.unit.dp
import com.habitspen.core.model.Mood
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.journal.sheets.JournalSheets
import com.habitspen.feature.journal.sheets.SheetLinks
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val noActions = JournalActions(onWrite = {})
private val noLinks = SheetLinks(onEdit = {}, onOpenHabit = {})

/** The Journal tab in the four themes and at 2× text, its other states in Light (stage-b.md §8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class JournalScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private fun light(name: String, state: JournalUiState) {
        rule.capture(name = name) {
            JournalContent(state = state, onEvent = {}, actions = noActions, bottomInset = 0.dp)
            JournalSheets(state = state, onEvent = {}, links = noLinks)
        }
    }

    @Test
    public fun list() {
        rule.captureMatrix(baseName = "c4_journal_list") {
            JournalContent(state = journalSample, onEvent = {}, actions = noActions, bottomInset = 0.dp)
        }
    }

    @Test
    public fun searchAndFilters() {
        val state = journalSample.copy(
            journalName = "Work",
            search = SearchState(open = true, text = "deep"),
            filters = listOf(ActiveFilter.OfMood(Mood.GREAT), ActiveFilter.OfTag("calm")),
        )
        light("c4_journal_filtered", state)
    }

    @Test
    public fun empty() {
        light("c4_journal_empty", JournalUiState(isReading = false, emptiness = Emptiness.NO_ENTRIES))
    }

    @Test
    public fun noMatches() {
        val state = JournalUiState(
            isReading = false,
            search = SearchState(open = true, text = "xyz"),
            emptiness = Emptiness.NO_MATCHES,
        )
        light("c4_journal_no_matches", state)
    }

    @Test
    public fun journalsSheet() {
        light("c4_journal_journals_sheet", journalSample.copy(sheet = JournalSheet.Journals(journalChoices)))
    }

    @Test
    public fun filterSheet() {
        light("c4_journal_filter_sheet", journalSample.copy(sheet = JournalSheet.Filter(filterOptions)))
    }

    @Test
    public fun editor() {
        light("c4_journal_editor", journalSample.copy(sheet = JournalSheet.Editor(journalEditor)))
    }

    @Test
    public fun deleteQuestion() {
        val asked = journalEditor.copy(question = EditorQuestion.DELETE)
        light("c4_journal_delete", journalSample.copy(sheet = JournalSheet.Editor(asked)))
    }
}
