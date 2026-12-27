package com.habitspen.feature.settings.data

import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.FileProblem
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A guest's backup file: saving it and putting it back, one thing at a time (GU-02, GU-06, GU-07). */
class GuestDataViewModelTest {

    @Test
    fun `a save asks for a window with today's name, and a second tap is ignored`() = onGuestPhone {
        val model = dataViewModel()

        model.onEvent(DataEvent.Start(DataAction.SAVE_BACKUP))
        model.onEvent(DataEvent.Start(DataAction.EXPORT_HABITS))

        assertEquals(expected = DataAction.SAVE_BACKUP, actual = model.state.value.busy)
        assertEquals(
            expected = PickRequest(Pick.SAVE_BACKUP, "habits-pen-backup-2026-12-23.json"),
            actual = model.state.value.pick,
        )
        model.onEvent(DataEvent.PickerShown)
        assertNull(model.state.value.pick)
        model.onEvent(DataEvent.Picked("backup"))
        scope.advanceUntilIdle()
        assertNull(model.state.value.busy)
        assertEquals(expected = DataNotice.BackupSaved, actual = model.state.value.notice)
    }

    @Test
    fun `the CSV files have their own names and sentences`() = onGuestPhone {
        val model = dataViewModel()

        model.onEvent(DataEvent.Start(DataAction.EXPORT_HABITS))
        assertEquals(expected = "habits-pen-entries-2026-12-23.csv", actual = model.state.value.pick?.suggestedName)
        model.onEvent(DataEvent.Picked("habits"))
        scope.advanceUntilIdle()
        assertEquals(expected = DataNotice.HabitsSaved, actual = model.state.value.notice)

        model.onEvent(DataEvent.Start(DataAction.EXPORT_JOURNAL))
        assertEquals(expected = "habits-pen-journal-2026-12-23.csv", actual = model.state.value.pick?.suggestedName)
        model.onEvent(DataEvent.Picked("journal"))
        scope.advanceUntilIdle()
        assertEquals(expected = DataNotice.JournalSaved, actual = model.state.value.notice)
    }

    @Test
    fun `closing the window changes nothing and says nothing`() = onGuestPhone {
        val model = dataViewModel()

        model.pick(DataAction.SAVE_BACKUP, uri = null)
        scope.advanceUntilIdle()

        assertEquals(expected = DataUiState(), actual = model.state.value)
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `a phone without a window for files says so`() = onGuestPhone {
        val model = dataViewModel()

        model.onEvent(DataEvent.Start(DataAction.RESTORE))
        model.onEvent(DataEvent.NoPicker)

        assertEquals(expected = DataNotice.NoPicker, actual = model.state.value.notice)
        assertNull(model.state.value.busy)
    }

    @Test
    fun `an answer nobody waits for is dropped`() = onGuestPhone {
        val model = dataViewModel()

        model.onEvent(DataEvent.Picked("backup"))
        scope.advanceUntilIdle()

        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `leaving the page lets a save run to its end`() = onGuestPhone {
        addHabit("Read")
        val model = dataViewModel()

        model.pick(DataAction.SAVE_BACKUP, "backup")
        model.viewModelScope.cancel()
        scope.advanceUntilIdle()

        assertTrue("backup" in storage.files)
        assertContentEquals(expected = emptyList(), actual = storage.deleted)
    }

    @Test
    fun `leaving the page lets a restore run to its end`() = onGuestPhone {
        addHabit("Read")
        val model = dataViewModel()
        model.pick(DataAction.SAVE_BACKUP, "backup")
        scope.advanceUntilIdle()
        addHabit("Run")
        model.pick(DataAction.RESTORE, "backup")
        scope.advanceUntilIdle()

        model.onEvent(DataEvent.Restore(replace = true))
        model.viewModelScope.cancel()
        scope.advanceUntilIdle()

        assertEquals(expected = listOf("Read"), actual = habitNames)
    }

    @Test
    fun `a failed save says so`() = onGuestPhone {
        storage.isFull = true
        val model = dataViewModel()

        model.pick(DataAction.SAVE_BACKUP, "backup")
        scope.advanceUntilIdle()

        assertEquals(expected = DataNotice.BackupFailed, actual = model.state.value.notice)
        assertContentEquals(expected = listOf("backup"), actual = storage.deleted)
    }

    @Test
    fun `a saved backup is put back only after Replace`() = onGuestPhone {
        addHabit("Read")
        val model = dataViewModel()
        model.pick(DataAction.SAVE_BACKUP, "backup")
        scope.advanceUntilIdle()
        addHabit("Walk")

        model.pick(DataAction.RESTORE, "backup")
        scope.advanceUntilIdle()
        val question = DataQuestion.Restore(habits = 1, routines = 0, journalEntries = 0, overLimits = false)
        assertEquals(expected = question, actual = model.state.value.question)
        model.onEvent(DataEvent.Restore(replace = false))
        scope.advanceUntilIdle()
        assertContentEquals(expected = listOf("Read", "Walk"), actual = habitNames)
        assertNull(model.state.value.busy)

        model.pick(DataAction.RESTORE, "backup")
        scope.advanceUntilIdle()
        model.onEvent(DataEvent.Restore(replace = true))
        scope.advanceUntilIdle()

        assertContentEquals(expected = listOf("Read"), actual = habitNames)
        assertEquals(expected = DataNotice.Restored, actual = model.state.value.notice)
        assertNull(model.state.value.busy)
    }

    @Test
    fun `a file that is no backup is told under the buttons and nothing is asked`() = onGuestPhone {
        storage.hold(uri = "letter", words = "Dear diary")
        val model = dataViewModel()

        model.pick(DataAction.RESTORE, "letter")
        scope.advanceUntilIdle()

        assertEquals(expected = RestoreProblem.Refused(FileProblem.NotABackup), actual = model.state.value.problem)
        assertNull(model.state.value.question)
        assertNull(model.state.value.busy)
    }

    @Test
    fun `a file the storage app will not hand over is its own sentence`() = onGuestPhone {
        storage.hold(uri = "backup", words = "{}")
        storage.isUnreadable = true
        val model = dataViewModel()

        model.pick(DataAction.RESTORE, "backup")
        scope.advanceUntilIdle()

        assertEquals(expected = RestoreProblem.Refused(FileProblem.SourceFailed), actual = model.state.value.problem)
    }
}
