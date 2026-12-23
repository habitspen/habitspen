package com.habitspen.core.designsystem.controls

import android.content.Context
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import java.time.chrono.IsoChronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.FormatStyle
import java.util.Locale

private const val MINUTES_PER_DAY = 24 * 60
private const val STEP_MINUTES = 15
private const val MINUTES_PER_HOUR = 60
private const val HOURS_HALF_DAY = 12
private val STEP_BUTTON = 48.dp
private val SMALL_STEP_BUTTON = 44.dp
private val LIGHT_READOUT = Color(0x8CFFFFFF)
private val LIGHT_READOUT_EDGE = Color(0x240A0A0A)

/** The readout's sizes: [large] on its own, small inside a switch card. */
private enum class ReadoutSize(val time: Float, val period: Int, val tracking: Float) {
    LARGE(time = 46f, period = 20, tracking = -1.8f),
    SMALL(time = 30f, period = 15, tracking = -1f),
}

/**
 * Formats [minutesOfDay] (`0..1439`) as 24-hour (`"07:30"`) or 12-hour (`"7:30 AM"`).
 */
public fun formatMinutesOfDay(minutesOfDay: Int, is24Hour: Boolean): String {
    val normalized = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    val hour24 = normalized / MINUTES_PER_HOUR
    val minute = normalized % MINUTES_PER_HOUR
    val minStr = minute.toString().padStart(length = 2, padChar = '0')
    if (is24Hour) {
        return "${hour24.toString().padStart(length = 2, padChar = '0')}:$minStr"
    }
    val period = if (hour24 < HOURS_HALF_DAY) "AM" else "PM"
    val hour12 = when (val mod = hour24 % HOURS_HALF_DAY) {
        0 -> HOURS_HALF_DAY
        else -> mod
    }
    return "$hour12:$minStr $period"
}

/**
 * Reads Android's 12/24-hour clock setting without touching forbidden `android.text.format` APIs.
 */
public fun isPhone24HourFormat(context: Context): Boolean {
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

/**
 * Reminder time stepper (`HpTimeStepper` in `hp_controls.dart`, stage-b.md §5):
 * steps by 15 minutes with `−`/`+` buttons, formats 12h or 24h per phone setting, and opens an
 * exact-minute picker when the time readout is tapped.
 */
@Composable
public fun HpTimeStepper(
    minutesOfDay: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    is24HourOverride: Boolean? = null,
    large: Boolean = true,
) {
    val context = LocalContext.current
    val colors = HpTheme.colors
    val is24Hour = is24HourOverride ?: remember(context) { isPhone24HourFormat(context) }
    var showExactPicker by remember { mutableStateOf(false) }
    val normalized = ((minutesOfDay % MINUTES_PER_DAY) + MINUTES_PER_DAY) % MINUTES_PER_DAY
    val formatted = formatMinutesOfDay(minutesOfDay = normalized, is24Hour = is24Hour)
    val tapHint = stringResource(R.string.ds_time_exact_hint)
    val size = if (large) ReadoutSize.LARGE else ReadoutSize.SMALL
    val button = if (large) STEP_BUTTON else SMALL_STEP_BUTTON

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            HpCircleButton(
                icon = HpUiIcons.MINUS,
                contentDescription = stringResource(R.string.ds_time_earlier),
                onClick = { onChange((normalized - STEP_MINUTES + MINUTES_PER_DAY) % MINUTES_PER_DAY) },
                diameter = button,
                iconSize = 18.dp,
                raised = true,
            )
            TimeReadout(text = formatted, hint = tapHint, size = size, onClick = { showExactPicker = true })
            HpCircleButton(
                icon = HpUiIcons.PLUS,
                contentDescription = stringResource(R.string.ds_time_later),
                onClick = { onChange((normalized + STEP_MINUTES) % MINUTES_PER_DAY) },
                diameter = button,
                iconSize = 18.dp,
                raised = true,
            )
        }
        BasicText(
            text = tapHint,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = colors.muted,
                textAlign = TextAlign.Center,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    if (showExactPicker) {
        ExactTimeDialog(
            initialMinutes = normalized,
            is24Hour = is24Hour,
            onDismiss = { showExactPicker = false },
            onConfirm = { picked ->
                showExactPicker = false
                onChange(picked)
            },
        )
    }
}

/** The time itself, a pill with a small pencil so that the exact-minute picker can be found. */
@Composable
private fun TimeReadout(text: String, hint: String, size: ReadoutSize, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R18)
    val periodAt = text.indexOf(' ')
    val readout = buildAnnotatedString {
        append(text)
        if (periodAt >= 0) {
            addStyle(
                style = SpanStyle(fontSize = size.period.sp, letterSpacing = 0.sp),
                start = periodAt,
                end = text.length,
            )
        }
    }
    Row(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .semantics { contentDescription = "$text. $hint" }
            .hpPress(onClick = onClick, haptic = HapticTick.LIGHT)
            .background(color = if (colors.isDark) colors.raised else LIGHT_READOUT, shape = shape)
            .border(width = 1.5.dp, color = if (colors.isDark) colors.lineStrong else LIGHT_READOUT_EDGE, shape = shape)
            .padding(start = 14.dp, top = 6.dp, end = 12.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = readout,
            maxLines = 1,
            style = HpType.display(
                sizeSp = size.time,
                weight = FontWeight.SemiBold,
                color = colors.ink,
                letterSpacingSp = size.tracking,
                lineHeightMultiple = 1f,
            ),
        )
        HpIcon(icon = HpHabitIcons.PENCIL, size = if (size == ReadoutSize.LARGE) 16.dp else 14.dp, tint = colors.muted)
    }
}

@Composable
private fun ExactTimeDialog(initialMinutes: Int, is24Hour: Boolean, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val colors = HpTheme.colors
    var hour24 by remember { mutableIntStateOf(initialMinutes / MINUTES_PER_HOUR) }
    var minute by remember { mutableIntStateOf(initialMinutes % MINUTES_PER_HOUR) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .padding(HpSpace.L)
                .fillMaxWidth()
                .background(color = colors.sheetBackground, shape = RoundedCornerShape(HpRadii.R24))
                .border(width = 1.dp, color = colors.hairBorder, shape = RoundedCornerShape(HpRadii.R24))
                .padding(HpSpace.L),
            verticalArrangement = Arrangement.spacedBy(HpSpace.M),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BasicText(
                text = stringResource(R.string.ds_time_picker_title),
                style = HpType.heading(sizeSp = 20f).copy(color = colors.ink),
            )
            BasicText(
                text = formatMinutesOfDay(minutesOfDay = hour24 * MINUTES_PER_HOUR + minute, is24Hour = is24Hour),
                style = HpType.numeric(sizeSp = 28f).copy(color = colors.accentText),
            )
            ExactTimeWheelRow(
                label = stringResource(R.string.ds_time_hour_label),
                onDecrement = { hour24 = (hour24 + 23) % 24 },
                onIncrement = { hour24 = (hour24 + 1) % 24 },
            )
            ExactTimeWheelRow(
                label = stringResource(R.string.ds_time_minute_label),
                onDecrement = { minute = (minute + 59) % MINUTES_PER_HOUR },
                onIncrement = { minute = (minute + 1) % MINUTES_PER_HOUR },
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
                HpPillButton(
                    label = stringResource(R.string.ds_cancel),
                    onClick = onDismiss,
                    primary = false,
                    modifier = Modifier.weight(1f),
                )
                HpPillButton(
                    label = stringResource(R.string.ds_time_done),
                    onClick = { onConfirm(hour24 * MINUTES_PER_HOUR + minute) },
                    primary = true,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ExactTimeWheelRow(label: String, onDecrement: () -> Unit, onIncrement: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(text = label, style = HpType.label().copy(color = colors.muted))
        Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.S)) {
            HpCircleButton(
                icon = HpUiIcons.MINUS,
                contentDescription = stringResource(R.string.ds_time_decrease_format, label),
                onClick = onDecrement,
            )
            HpCircleButton(
                icon = HpUiIcons.PLUS,
                contentDescription = stringResource(R.string.ds_time_increase_format, label),
                onClick = onIncrement,
            )
        }
    }
}
