package com.habitspen.core.reminders

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Lets a person hear a Routine's sound and feel its vibration before choosing (E-05,
 * stage-d-reminders.md §5.2). It is heard with the phone on vibrate too, as music is.
 *
 * The player belongs to one worker. There, a sound that was stopped or replaced meanwhile isn't
 * started any more.
 */
public class RingPreview(context: Context, private val scope: CoroutineScope, io: CoroutineDispatcher) {
    private val context: Context = context.applicationContext ?: context
    private val worker = io.limitedParallelism(1)
    private val wanted = MutableStateFlow<RoutineSound?>(null)

    // The editor calls toggle and stop on Main. Only the latest request may start playback.
    private var request: Job? = null

    /** Only on [worker]. */
    private var player: MediaPlayer? = null

    /** The sound that plays, or null. */
    public val playing: StateFlow<RoutineSound?> = wanted.asStateFlow()

    /** Plays [sound] from its beginning, or stops it if it is the one that plays. Silent only stops. */
    public fun toggle(sound: RoutineSound) {
        wanted.update { now -> sound.takeIf { it != now && it.rawName != null } }
        catchUp()
    }

    /** Stops what plays. */
    public fun stop() {
        if (wanted.value == null) return
        wanted.value = null
        catchUp()
    }

    /** Buzzes once in the pattern of [vibration]; None is quiet. */
    public fun buzz(vibration: RoutineVibration) {
        val pattern = vibration.waveform ?: return
        vibrator().vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    private fun catchUp() {
        request?.cancel()
        request = scope.launch(worker) {
            player?.release()
            player = wanted.value?.let { play(it) }
        }
    }

    /** Only on [worker]. */
    private fun CoroutineScope.play(sound: RoutineSound): MediaPlayer? {
        val name = sound.rawName ?: return null
        val new = MediaPlayer()
        return try {
            new.setAudioAttributes(TRIAL_AUDIO)
            new.setDataSource(context, soundAddress(context, name))
            new.setOnCompletionListener { ended(it, sound) }
            new.prepare()
            if (!isActive) {
                new.release()
                return null
            }
            new.start()
            new
        } catch (_: IOException) {
            // The phone can't play it: the button goes back to its triangle.
            new.release()
            wanted.compareAndSet(sound, null)
            null
        }
    }

    private fun ended(finished: MediaPlayer, sound: RoutineSound) {
        scope.launch(worker) {
            if (player === finished) {
                finished.release()
                player = null
                wanted.compareAndSet(sound, null)
            }
        }
    }

    private fun vibrator(): Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    } else {
        context.getSystemService(Vibrator::class.java)
    }

    private companion object {
        val TRIAL_AUDIO: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    }
}
