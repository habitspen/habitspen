package com.habitspen.core.reminders

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.net.Uri
import com.habitspen.core.domain.routine.RingKind
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.foldCase

private const val HABIT_CHANNEL = "habit_reminders"
private const val ROUTINE_PREFIX = "routine_v1_"

/** The file under `res/raw` that [RoutineSound] plays, or null for Silent. */
internal val RoutineSound.rawName: String?
    get() = when (this) {
        RoutineSound.SUNRISE -> "hp_sunrise"
        RoutineSound.CHIME -> "hp_chime"
        RoutineSound.SOFT_BELL -> "hp_soft_bell"
        RoutineSound.MARIMBA -> "hp_marimba"
        RoutineSound.SILENT -> null
    }

/** Pause, on, off, on … in milliseconds as Android wants it, or null for None. */
// Reason: these are the patterns themselves, each used once (stage-d-reminders.md §4).
@Suppress("MagicNumber")
internal val RoutineVibration.waveform: LongArray?
    get() = when (this) {
        RoutineVibration.NONE -> null
        RoutineVibration.HEARTBEAT -> longArrayOf(0, 120, 80, 220)
        RoutineVibration.PULSE -> longArrayOf(0, 150, 150, 150, 150, 150)
        RoutineVibration.LONG_WAVE -> longArrayOf(0, 700)
        RoutineVibration.RAPID -> longArrayOf(0, 60, 50, 60, 50, 60, 50, 60)
    }

/** Where Android finds a sound by its name. Numbers of files change with every build. */
internal fun soundAddress(context: Context, rawName: String): Uri =
    Uri.parse("android.resource://${context.packageName}/raw/$rawName")

/**
 * Android's notification channels (R-03, stage-d-reminders.md §4). A channel keeps its sound and
 * vibration for good, so each pair a Routine can have is a channel of its own.
 */
internal class RingChannels(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun idOf(ring: RingKind): String = when (ring) {
        RingKind.Habit -> HABIT_CHANNEL
        is RingKind.Routine -> "$ROUTINE_PREFIX${ring.sound.wire}_${ring.vibration.wire}"
    }

    /** Makes the channel of [ring] unless it is there. */
    fun ensure(ring: RingKind) {
        val channel = when (ring) {
            RingKind.Habit -> habitChannel()
            is RingKind.Routine -> routineChannel(ring)
        }
        manager.createNotificationChannel(channel)
    }

    /** Takes away the Routines' channels that none of [used] needs. */
    fun prune(used: Set<RingKind>) {
        val wanted = used.map(::idOf).toSet()
        manager.notificationChannels
            .map { it.id }
            .filter { it.startsWith(ROUTINE_PREFIX) && it !in wanted }
            .forEach(manager::deleteNotificationChannel)
    }

    private fun habitChannel(): NotificationChannel {
        val name = context.getString(R.string.channel_habits)
        return NotificationChannel(HABIT_CHANNEL, name, NotificationManager.IMPORTANCE_HIGH).apply {
            description = context.getString(R.string.channel_habits_description)
            enableVibration(true)
        }
    }

    private fun routineChannel(ring: RingKind.Routine): NotificationChannel {
        val sound = context.getString(nameOf(ring.sound))
        val vibration = context.getString(nameOf(ring.vibration))
        val pattern = ring.vibration.waveform
        val name = context.getString(R.string.channel_routine, sound, vibration)
        return NotificationChannel(idOf(ring), name, NotificationManager.IMPORTANCE_HIGH).apply {
            description = if (pattern == null) {
                context.getString(R.string.channel_routine_description_still, sound.foldCase())
            } else {
                context.getString(R.string.channel_routine_description, sound.foldCase(), vibration.foldCase())
            }
            setSound(ring.sound.rawName?.let { soundAddress(context, it) }, RING_AUDIO)
            enableVibration(pattern != null)
            if (pattern != null) vibrationPattern = pattern
        }
    }

    private fun nameOf(sound: RoutineSound): Int = when (sound) {
        RoutineSound.SUNRISE -> R.string.ring_sunrise
        RoutineSound.CHIME -> R.string.ring_chime
        RoutineSound.SOFT_BELL -> R.string.ring_soft_bell
        RoutineSound.MARIMBA -> R.string.ring_marimba
        RoutineSound.SILENT -> R.string.ring_silent
    }

    private fun nameOf(vibration: RoutineVibration): Int = when (vibration) {
        RoutineVibration.NONE -> R.string.buzz_none
        RoutineVibration.HEARTBEAT -> R.string.buzz_heartbeat
        RoutineVibration.PULSE -> R.string.buzz_pulse
        RoutineVibration.LONG_WAVE -> R.string.buzz_long_wave
        RoutineVibration.RAPID -> R.string.buzz_rapid
    }

    private companion object {
        val RING_AUDIO: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
