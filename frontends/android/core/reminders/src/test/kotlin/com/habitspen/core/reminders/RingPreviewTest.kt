package com.habitspen.core.reminders

import android.media.MediaPlayer
import android.os.Looper
import android.os.Vibrator
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource
import java.io.IOException

private const val LENGTH_MS = 500

/** One sound at a time, and none that was stopped (R-04, E-05, stage-d-reminders.md §5.2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class RingPreviewTest {
    private val context = RuntimeEnvironment.getApplication()
    private val players = mutableListOf<MediaPlayer>()

    private fun previewTest(body: TestScope.(RingPreview) -> Unit) = runTest {
        for (sound in RoutineSound.entries) {
            val source = DataSource.toDataSource(context, soundAddress(context, sound.rawName ?: continue))
            ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo(LENGTH_MS, 0))
        }
        ShadowMediaPlayer.setCreateListener { player, _ -> players += player }
        body(RingPreview(context, backgroundScope, StandardTestDispatcher(testScheduler)))
        ShadowMediaPlayer.setCreateListener(null)
    }

    private fun playing(): Int = players.count { shadowOf(it).state == ShadowMediaPlayer.State.STARTED }

    @Test
    public fun `a second sound replaces the first, the same one stops`() = previewTest { preview ->
        preview.toggle(RoutineSound.CHIME)
        runCurrent()
        assertEquals(RoutineSound.CHIME, preview.playing.value)
        preview.toggle(RoutineSound.MARIMBA)
        runCurrent()
        assertEquals(RoutineSound.MARIMBA, preview.playing.value)
        assertEquals(1, playing())

        preview.toggle(RoutineSound.MARIMBA)
        runCurrent()
        assertNull(preview.playing.value)
        assertEquals(0, playing())
    }

    @Test
    public fun `two quick taps on different sounds prepare only the last choice`() = previewTest { preview ->
        preview.toggle(RoutineSound.CHIME)
        preview.toggle(RoutineSound.MARIMBA)
        runCurrent()

        assertEquals(1, players.size)
        assertEquals(RoutineSound.MARIMBA, preview.playing.value)
        assertEquals(1, playing())
    }

    @Test
    public fun `stopped before it was ready, it plays nothing`() = previewTest { preview ->
        preview.toggle(RoutineSound.CHIME)
        preview.stop()
        runCurrent()

        assertNull(preview.playing.value)
        assertEquals(0, playing())
    }

    @Test
    public fun `Silent stops what plays`() = previewTest { preview ->
        preview.toggle(RoutineSound.CHIME)
        runCurrent()
        preview.toggle(RoutineSound.SILENT)
        runCurrent()

        assertNull(preview.playing.value)
        assertEquals(0, playing())
    }

    @Test
    public fun `at its end the button goes back`() = previewTest { preview ->
        preview.toggle(RoutineSound.CHIME)
        runCurrent()
        shadowOf(players.single()).invokeCompletionListener()
        shadowOf(Looper.getMainLooper()).idle()
        runCurrent()

        assertNull(preview.playing.value)
    }

    @Test
    public fun `a sound the phone can't play leaves the button as it was`() = previewTest { preview ->
        val source = DataSource.toDataSource(context, soundAddress(context, "hp_chime"))
        ShadowMediaPlayer.addException(source, IOException("no codec"))
        preview.toggle(RoutineSound.CHIME)
        runCurrent()

        assertNull(preview.playing.value)
    }

    @Test
    public fun `a vibration buzzes once in its pattern, None is quiet`() = previewTest { preview ->
        val vibrator = shadowOf(context.getSystemService(Vibrator::class.java))
        preview.buzz(RoutineVibration.NONE)
        assertNull(vibrator.pattern)

        preview.buzz(RoutineVibration.HEARTBEAT)
        assertArrayEquals(longArrayOf(0, 120, 80, 220), vibrator.pattern)
        assertEquals(-1, vibrator.repeat)
    }
}
