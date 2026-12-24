package com.habitspen.core.designsystem.theme

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

/** Whether the phone writes times in 24 hours; null outside [HpTheme]. Not static: only times are written again. */
internal val LocalPhone24Hour: ProvidableCompositionLocal<Boolean?> = compositionLocalOf { null }

/** Reads Android's 12/24-hour clock setting without touching forbidden `android.text.format` APIs. */
internal fun isPhone24HourFormat(context: Context): Boolean {
    val setting = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
    if (setting == "24") return true
    if (setting == "12") return false
    val pattern = DateTimeFormatterBuilder.getLocalizedDateTimePattern(
        null,
        FormatStyle.SHORT,
        IsoChronology.INSTANCE,
        Locale.getDefault(),
    )
    return pattern.contains('H') || pattern.contains('k')
}

/** The phone's setting, followed while the app is open: Android rebuilds no screen when it changes. */
@Composable
internal fun rememberPhone24Hour(): Boolean {
    val context = LocalContext.current
    var is24Hour by remember(context) { mutableStateOf(isPhone24HourFormat(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                is24Hour = isPhone24HourFormat(context)
            }
        }
        val setting = Settings.System.getUriFor(Settings.System.TIME_12_24)
        context.contentResolver.registerContentObserver(setting, false, observer)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return is24Hour
}
