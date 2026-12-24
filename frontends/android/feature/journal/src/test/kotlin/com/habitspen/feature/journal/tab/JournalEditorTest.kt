package com.habitspen.feature.journal.tab

import com.habitspen.core.data.NewJournalEntry
import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.model.PaletteColor
import com.habitspen.feature.journal.Journaling
import com.habitspen.feature.journal.TODAY
import com.habitspen.feature.journal.journaling
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The journal editor (J-01, `journal_editor_sheet.dart`). */
class JournalEditorTest {

    @BeforeTest
    fun setMain() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun JournalViewModel.editor(): JournalEditorState = assertIs<JournalSheet.Editor>(state.value.sheet).editor

    private fun Journaling.names(): List<String> = snapshot().journals.map { it.name }

    private fun JournalViewModel.said(): JournalNotice? = state.value.notice?.notice

    /** J-01. */
    @Test
    fun `a new journal is orange, may be added once named, and says so`() = runTest {
        journaling(this) {
            val model = model()
            send(model, JournalEvent.OpenJournals, JournalEvent.OpenEditor(null))
            assertEquals(expected = PaletteColor.ORANGE, actual = model.editor().color)
            assertTrue(!model.editor().canSave)

            send(model, JournalEvent.EditorName("  Work "))
            assertTrue(model.editor().canSave)
            send(model, JournalEvent.EditorColor(PaletteColor.GREEN), JournalEvent.EditorSave)

            assertNull(model.state.value.sheet)
            assertEquals(expected = JournalNotice.Added("Work"), actual = model.said())
            assertEquals(expected = PaletteColor.GREEN, actual = snapshot().journals.last().color)
        }
    }

    /** J-01. */
    @Test
    fun `a changed journal is saved, and an unchanged one has nothing to save`() = runTest {
        journaling(this) {
            val work = journal("Work")
            val model = model()
            send(model, JournalEvent.OpenEditor(work))
            assertTrue(!model.editor().canSave)
            assertTrue(!model.editor().isMain)

            send(model, JournalEvent.EditorName("Office"), JournalEvent.EditorSave)

            assertEquals(expected = JournalNotice.Saved, actual = model.said())
            assertTrue("Office" in names())
        }
    }

    /** J-01. */
    @Test
    fun `closing a changed editor asks first`() = runTest {
        journaling(this) {
            val model = model()
            send(model, JournalEvent.OpenEditor(null), JournalEvent.EditorName("Trips"), JournalEvent.EditorClose)
            assertEquals(expected = EditorQuestion.DISCARD, actual = model.editor().question)

            send(model, JournalEvent.EditorClose)
            assertNull(model.editor().question)

            send(model, JournalEvent.EditorClose, JournalEvent.EditorDiscard)
            assertNull(model.state.value.sheet)
        }
    }

    /** J-01. */
    @Test
    fun `deleting a journal names how many entries go with it`() = runTest {
        journaling(this) {
            val work = journal("Work")
            entry(NewJournalEntry(day = TODAY, body = "At the desk", journal = work))
            val model = model()
            send(model, JournalEvent.OpenEditor(work), JournalEvent.EditorAskDelete)
            assertEquals(expected = EditorQuestion.DELETE, actual = model.editor().question)
            assertEquals(expected = 1, actual = model.editor().entries)

            send(model, JournalEvent.EditorDelete)

            assertNull(model.state.value.sheet)
            assertEquals(expected = JournalNotice.Deleted("Work"), actual = model.said())
            assertEquals(expected = 0, actual = model.state.value.count)
        }
    }

    /** J-01. */
    @Test
    fun `the main journal is marked as one that stays`() = runTest {
        journaling(this) {
            entry("Something")
            val model = model()
            val main = snapshot().journals.single { it.isMain }.id

            send(model, JournalEvent.OpenEditor(main))

            assertTrue(model.editor().isMain)
        }
    }

    /** J-01: a refusal stays in the editor with what was typed. */
    @Test
    fun `one journal too many is refused and keeps the name`() = runTest {
        journaling(this) {
            entry("Something")
            repeat(MAX_JOURNALS - snapshot().journals.size) { journal("Journal $it") }
            val model = model()

            send(model, JournalEvent.OpenEditor(null), JournalEvent.EditorName("One more"), JournalEvent.EditorSave)

            assertNotNull(model.editor().problem)
            assertEquals(expected = "One more", actual = model.editor().name)
            assertNull(model.said())
        }
    }
}
