package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.isPhone24HourFormat
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.minuteOfDay
import java.time.LocalTime

private const val MINUTES_PER_HOUR = 60
private const val MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR

/** [time] as the phone writes times: "6:30 AM" or "06:30". */
@Composable
public fun clockText(time: LocalTime): String {
    val context = LocalContext.current
    val is24Hour = remember(context) { isPhone24HourFormat(context) }
    return formatMinutesOfDay(minutesOfDay = time.minuteOfDay, is24Hour = is24Hour)
}

/**
 * How long a Routine's window lasts (`formatRoutineDuration`): "4 h", "1 h 30 m" or "45 m";
 * null without an end or when both times are equal. A window may pass midnight.
 */
@Composable
public fun durationText(time: RoutineTime): String? {
    val end = time.end ?: return null
    val length = (end.minuteOfDay - time.start.minuteOfDay + MINUTES_PER_DAY) % MINUTES_PER_DAY
    if (length == 0) return null
    val hours = length / MINUTES_PER_HOUR
    val minutes = length % MINUTES_PER_HOUR
    return when {
        hours > 0 && minutes > 0 -> stringResource(R.string.ui_duration_hours_minutes, hours, minutes)
        hours > 0 -> stringResource(R.string.ui_duration_hours, hours)
        else -> stringResource(R.string.ui_duration_minutes, minutes)
    }
}

/** How long until a Routine begins (`formatStartsIn`): "Starts in 1 h 5 min", "Starts now". */
@Composable
public fun startsInText(minutes: Int): String {
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        minutes <= 0 -> stringResource(R.string.ui_starts_now)
        hours > 0 && rest > 0 -> stringResource(R.string.ui_starts_in_h_min, hours, rest)
        hours > 0 -> stringResource(R.string.ui_starts_in_h, hours)
        else -> stringResource(R.string.ui_starts_in_min, rest)
    }
}

/** A Routine's sound by name. */
@Composable
public fun soundName(sound: RoutineSound): String = stringResource(
    when (sound) {
        RoutineSound.SUNRISE -> R.string.ui_sound_sunrise
        RoutineSound.CHIME -> R.string.ui_sound_chime
        RoutineSound.SOFT_BELL -> R.string.ui_sound_soft_bell
        RoutineSound.MARIMBA -> R.string.ui_sound_marimba
        RoutineSound.SILENT -> R.string.ui_sound_silent
    },
)

/** The line that describes a sound. */
@Composable
public fun soundHint(sound: RoutineSound): String = stringResource(
    when (sound) {
        RoutineSound.SUNRISE -> R.string.ui_sound_sunrise_hint
        RoutineSound.CHIME -> R.string.ui_sound_chime_hint
        RoutineSound.SOFT_BELL -> R.string.ui_sound_soft_bell_hint
        RoutineSound.MARIMBA -> R.string.ui_sound_marimba_hint
        RoutineSound.SILENT -> R.string.ui_sound_silent_hint
    },
)

/** A Routine's vibration by name. */
@Composable
public fun vibrationName(vibration: RoutineVibration): String = stringResource(
    when (vibration) {
        RoutineVibration.NONE -> R.string.ui_vibe_none
        RoutineVibration.HEARTBEAT -> R.string.ui_vibe_heartbeat
        RoutineVibration.PULSE -> R.string.ui_vibe_pulse
        RoutineVibration.LONG_WAVE -> R.string.ui_vibe_long_wave
        RoutineVibration.RAPID -> R.string.ui_vibe_rapid
    },
)

/** The line that describes a vibration. */
@Composable
public fun vibrationHint(vibration: RoutineVibration): String = stringResource(
    when (vibration) {
        RoutineVibration.NONE -> R.string.ui_vibe_none_hint
        RoutineVibration.HEARTBEAT -> R.string.ui_vibe_heartbeat_hint
        RoutineVibration.PULSE -> R.string.ui_vibe_pulse_hint
        RoutineVibration.LONG_WAVE -> R.string.ui_vibe_long_wave_hint
        RoutineVibration.RAPID -> R.string.ui_vibe_rapid_hint
    },
)

/** How a Routine that rings will sound (`hpRoutineAlertText`): "Chime · Pulse". */
@Composable
public fun alertText(sound: RoutineSound, vibration: RoutineVibration): String {
    if (sound == RoutineSound.SILENT && vibration == RoutineVibration.NONE) {
        return stringResource(R.string.ui_alert_banner_only)
    }
    val vibrationText = if (vibration == RoutineVibration.NONE) {
        stringResource(R.string.ui_alert_no_vibration)
    } else {
        vibrationName(vibration)
    }
    return stringResource(R.string.ui_alert_format, soundName(sound), vibrationText)
}
