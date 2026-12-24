package com.habitspen.feature.settings.data

import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.Mode
import com.habitspen.core.model.ThemeId
import kotlinx.coroutines.test.advanceUntilIdle
import org.junit.jupiter.api.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** **Delete guest data** asks first, and keeps how the app looks (GU-02). */
class DeleteGuestDataTest {

    @Test
    fun `it asks first, and Keep my data keeps everything`() = onGuestPhone {
        addHabit("Read")
        val model = dataViewModel()

        model.onEvent(DataEvent.AskDelete)
        assertEquals(expected = DataQuestion.DeleteAll, actual = model.state.value.question)
        model.onEvent(DataEvent.Delete(confirmed = false))
        scope.advanceUntilIdle()

        assertNull(model.state.value.question)
        assertContentEquals(expected = listOf("Read"), actual = habitNames)
    }

    @Test
    fun `deleting leaves a phone nobody uses, with its theme`() = onGuestPhone {
        addHabit("Read")
        store.settings.set(DeviceSetting.Theme(ThemeId.DARK))
        val model = dataViewModel()

        model.onEvent(DataEvent.AskDelete)
        model.onEvent(DataEvent.Delete(confirmed = true))
        scope.advanceUntilIdle()

        assertEquals(expected = Mode.SIGNED_OUT, actual = snapshot.meta.mode)
        assertEquals(expected = ThemeId.DARK, actual = snapshot.meta.appearance.theme)
        assertContentEquals(expected = emptyList(), actual = habitNames)
    }

    @Test
    fun `a backup saved from the card is finished before anything is deleted`() = onGuestPhone {
        addHabit("Read")
        val model = dataViewModel()
        model.onEvent(DataEvent.AskDelete)

        model.onEvent(DataEvent.Start(DataAction.SAVE_BACKUP))
        model.onEvent(DataEvent.Delete(confirmed = true))
        scope.advanceUntilIdle()
        assertEquals(expected = DataQuestion.DeleteAll, actual = model.state.value.question)
        assertContentEquals(expected = listOf("Read"), actual = habitNames)

        model.onEvent(DataEvent.Picked("backup"))
        scope.advanceUntilIdle()
        assertEquals(expected = DataNotice.BackupSaved, actual = model.state.value.notice)
        model.onEvent(DataEvent.Delete(confirmed = true))
        scope.advanceUntilIdle()

        assertContentEquals(expected = emptyList(), actual = habitNames)
    }
}
