package com.habitspen.feature.settings.data

import com.habitspen.core.data.FileProblem
import com.habitspen.core.data.ImportMode
import com.habitspen.core.testing.SharedFiles
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Importing a file: what it holds is shown first, and replacing takes two taps (ST-06). */
class ImportViewModelTest {

    private fun GuestPhone.pickSample(model: DataViewModel) {
        storage.hold(uri = "sample", words = SharedFiles.readSharedText("import-cases/habits-sample.csv"))
        model.pick(DataAction.IMPORT, "sample")
        scope.advanceUntilIdle()
    }

    @Test
    fun `the sheet shows what the file holds, merged unless told otherwise`() = onGuestPhone {
        val model = dataViewModel()

        pickSample(model)

        val preview = ImportPreview(
            label = "Habits CSV",
            routines = 1,
            habits = 2,
            checkIns = 3,
            journals = 0,
            journalEntries = 0,
            skippedRows = 0,
        )
        assertEquals(expected = preview, actual = model.state.value.import)
        assertEquals(expected = DataAction.IMPORT, actual = model.state.value.busy)
    }

    @Test
    fun `a merge adds to what is here`() = onGuestPhone {
        addHabit("Walk")
        val model = dataViewModel()
        pickSample(model)

        model.onEvent(DataEvent.ConfirmImport)
        scope.advanceUntilIdle()

        assertEquals(expected = 3, actual = habitNames.size)
        assertNull(model.state.value.import)
        assertNull(model.state.value.busy)
        assertEquals(expected = DataNotice.Imported, actual = model.state.value.notice)
    }

    @Test
    fun `Replace all takes a second tap, which changing the way takes back`() = onGuestPhone {
        addHabit("Walk")
        val model = dataViewModel()
        pickSample(model)

        model.onEvent(DataEvent.ChooseMode(ImportMode.REPLACE_ALL))
        model.onEvent(DataEvent.ConfirmImport)
        scope.advanceUntilIdle()
        assertEquals(expected = true, actual = model.state.value.import?.isConfirming)
        assertContentEquals(expected = listOf("Walk"), actual = habitNames)

        model.onEvent(DataEvent.ChooseMode(ImportMode.MERGE))
        assertEquals(expected = false, actual = model.state.value.import?.isConfirming)
        model.onEvent(DataEvent.ChooseMode(ImportMode.REPLACE_ALL))
        model.onEvent(DataEvent.ConfirmImport)
        model.onEvent(DataEvent.ConfirmImport)
        scope.advanceUntilIdle()

        assertEquals(expected = 2, actual = habitNames.size)
        assertTrue("Walk" !in habitNames)
    }

    @Test
    fun `Cancel leaves the phone as it was and frees the buttons`() = onGuestPhone {
        addHabit("Walk")
        val model = dataViewModel()
        pickSample(model)

        model.onEvent(DataEvent.CancelImport)
        scope.advanceUntilIdle()

        assertNull(model.state.value.import)
        assertNull(model.state.value.busy)
        assertContentEquals(expected = listOf("Walk"), actual = habitNames)
    }

    @Test
    fun `the sheet can't be closed while the file is being taken in`() = onGuestPhone {
        val model = dataViewModel()
        pickSample(model)

        model.onEvent(DataEvent.ConfirmImport)
        model.onEvent(DataEvent.CancelImport)

        assertEquals(expected = true, actual = model.state.value.import?.isImporting)
        scope.advanceUntilIdle()
        assertEquals(expected = 2, actual = habitNames.size)
    }

    @Test
    fun `a file that is none of the four is said in a toast`() = onGuestPhone {
        storage.hold(uri = "list", words = "a,b\n1,2\n")
        val model = dataViewModel()

        model.pick(DataAction.IMPORT, "list")
        scope.advanceUntilIdle()

        assertEquals(expected = DataNotice.ImportRefused(FileProblem.UnknownColumns), actual = model.state.value.notice)
        assertNull(model.state.value.import)
        assertNull(model.state.value.busy)
    }
}
