package com.habitspen.core.reminders

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import com.habitspen.core.domain.routine.RingKind
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Which channel each sound and vibration gets (R-03, R-04, stage-d-reminders.md §4). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = ReminderTestApp::class)
public class RingChannelsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val channels = RingChannels(context)

    private fun channelOf(sound: RoutineSound, vibration: RoutineVibration): NotificationChannel {
        val ring = RingKind.Routine(sound = sound, vibration = vibration)
        channels.ensure(ring)
        return manager.getNotificationChannel(channels.idOf(ring))
    }

    @Test
    public fun `a Routine's channel has its sound and its pattern`() {
        val channel = channelOf(RoutineSound.SOFT_BELL, RoutineVibration.LONG_WAVE)

        assertEquals("routine_v1_soft_bell_long_wave", channel.id)
        assertEquals("Routine · Soft bell · Long wave", channel.name)
        assertEquals("Routine reminders (soft bell, long wave vibration)", channel.description)
        assertEquals("android.resource://${context.packageName}/raw/hp_soft_bell", channel.sound.toString())
        assertEquals(NotificationManager.IMPORTANCE_HIGH, channel.importance)
        assertTrue(channel.shouldVibrate())
        assertArrayEquals(longArrayOf(0, 700), channel.vibrationPattern)
    }

    @Test
    public fun `Silent has no sound and None no vibration`() {
        assertNull(channelOf(RoutineSound.SILENT, RoutineVibration.HEARTBEAT).sound)

        val still = channelOf(RoutineSound.CHIME, RoutineVibration.NONE)
        assertFalse(still.shouldVibrate())
        assertEquals("Routine reminders (chime, no vibration)", still.description)
    }

    // Reason: Android finds a channel's sound by its name too, and the build must not drop it.
    @SuppressLint("DiscouragedApi")
    @Test
    public fun `every sound has a file and every vibration its pattern`() {
        for (sound in RoutineSound.entries) {
            val name = sound.rawName ?: continue
            assertTrue(name, context.resources.getIdentifier(name, "raw", context.packageName) != 0)
        }
        val patterns = RoutineVibration.entries.map { it.waveform?.toList() }
        assertEquals(
            listOf(
                null,
                listOf(0L, 120L, 80L, 220L),
                listOf(0L, 150L, 150L, 150L, 150L, 150L),
                listOf(0L, 700L),
                listOf(0L, 60L, 50L, 60L, 50L, 60L, 50L, 60L),
            ),
            patterns,
        )
    }

    @Test
    public fun `habits ring with the phone's own sound`() {
        channels.ensure(RingKind.Habit)
        val channel = manager.getNotificationChannel("habit_reminders")

        assertEquals("Habit reminders", channel.name)
        assertEquals("Reminders at the times you set for individual habits", channel.description)
        assertTrue(channel.shouldVibrate())
    }

    @Test
    public fun `channels no Routine uses go, the habits' stays`() {
        channels.ensure(RingKind.Habit)
        channelOf(RoutineSound.CHIME, RoutineVibration.PULSE)
        channelOf(RoutineSound.CHIME, RoutineVibration.NONE)

        channels.prune(setOf(RingKind.Routine(sound = RoutineSound.CHIME, vibration = RoutineVibration.NONE)))

        assertEquals(
            setOf("habit_reminders", "routine_v1_chime_none"),
            manager.notificationChannels.map { it.id }.toSet(),
        )
    }
}
