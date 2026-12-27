package com.habitspen.feature.tiles.routine

import com.habitspen.core.model.RoutineSound
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer

/** What ends the sound that is being tried in the Routine editor (stage-d-reminders.md §5.2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class RoutineSoundStopsTest {

    @Before
    public fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        ShadowMediaPlayer.setMediaInfoProvider { ShadowMediaPlayer.MediaInfo() }
    }

    @After
    public fun resetMain() {
        Dispatchers.resetMain()
    }

    @Test
    public fun `it stops with the last day, with the time, when paused and when saved`() = runTest {
        editors(this) {
            val model = routineEditor()
            val stops: List<RoutineEditorEvent> = listOf(
                RoutineEditorEvent.TrySound(RoutineSound.CHIME),
                RoutineEditorEvent.PickSound(RoutineSound.SILENT),
                RoutineEditorEvent.Paused,
                RoutineEditorEvent.Edit { copy(weekdays = 0) },
                RoutineEditorEvent.Edit { copy(weekdays = 1).withTime(false) },
                RoutineEditorEvent.Edit { copy(name = "Evening").withTime(true) },
            )
            for (stop in stops.dropLast(1)) {
                model.onEvent(RoutineEditorEvent.TrySound(RoutineSound.CHIME))
                assertEquals(RoutineSound.CHIME, preview.playing.value)
                model.onEvent(stop)
                assertNull(preview.playing.value)
            }
            model.onEvent(stops.last())
            model.onEvent(RoutineEditorEvent.PickSound(RoutineSound.MARIMBA))
            settle()
            assertEquals(RoutineSound.MARIMBA, model.state.value.playing)
            assertEquals(RoutineSound.MARIMBA, model.state.value.draft.sound)
            model.onEvent(RoutineEditorEvent.Save)
            settle()
            assertNull(preview.playing.value)
            assertTrue(snapshot().routines.isNotEmpty())
        }
    }
}
