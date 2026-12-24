package com.habitspen.feature.today.routines

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.controls.formatMinutesOfDay
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.isPhone24HourFormat
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveRoutineIconName
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.RoutineCardColors
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.minuteOfDay
import com.habitspen.core.ui.ScaleDown
import com.habitspen.core.ui.durationText
import com.habitspen.feature.today.R
import com.habitspen.feature.today.RoutineCard
import com.habitspen.feature.today.RoutineStatus

private const val ICON_PRESSED = 0.90f
private const val LONG_STATUS = 10

/** From this size of text the pill stands under the name. */
private const val LARGE_TEXT = 1.35f

/** From this size of text the length stands under the time. */
private const val HUGE_TEXT = 1.5f
private const val TIME_LINE = 1.1f
private const val RANGE_LINE = 22f / 24f * HpType.INHERITED_LINE
private const val PILL_SHARE = 0.45f

/** How much larger than usual the person has made the text. */
@Composable
private fun textScale(): Float = with(LocalDensity.current) { 14.sp.toDp() / 14.dp }

/** The card's icon, its name and what is left. The icon opens the editor when [onEdit] is there. */
@Composable
internal fun CardTitle(card: RoutineCard, ink: CardInk, onEdit: (() -> Unit)?) {
    val status = statusText(card.status)
    val isLarge = textScale() >= LARGE_TEXT
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val width = maxWidth
        val isStacked = width < 260.dp || isLarge || status.length > LONG_STATUS
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(card = card, tint = ink.own, onEdit = onEdit)
                BasicText(
                    text = card.name,
                    modifier = Modifier.weight(1f).padding(start = 12.dp).clearAndSetSemantics {},
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.display(
                        sizeSp = 21f,
                        weight = FontWeight.SemiBold,
                        color = HpTheme.colors.ink,
                        letterSpacingSp = -0.3f,
                        lineHeightMultiple = 1.18f,
                    ).forName(card.name),
                )
                if (!isStacked) {
                    StatusPill(
                        card = card,
                        text = status,
                        ink = ink,
                        modifier = Modifier.padding(start = 8.dp).widthIn(max = width * PILL_SHARE),
                    )
                }
            }
            if (isStacked) StatusPill(card = card, text = status, ink = ink)
        }
    }
}

@Composable
private fun CardIcon(card: RoutineCard, tint: Color, onEdit: (() -> Unit)?) {
    val spoken = stringResource(R.string.today_routine_edit_cd, card.name)
    Box(
        modifier = Modifier
            .then(
                if (onEdit == null) {
                    Modifier
                } else {
                    Modifier
                        .semantics { contentDescription = spoken }
                        .hpPress(onClick = onEdit, pressedScale = ICON_PRESSED, haptic = null)
                },
            )
            .wrapContentSize()
            .size(44.dp)
            .background(
                color = tint.copy(alpha = if (HpTheme.colors.isDark) 0.22f else 0.16f),
                shape = RoundedCornerShape(13.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveRoutineIconName(card.icon),
            size = 24.dp,
            active = card.allDone,
            tint = tint,
            fillColor = tint.copy(alpha = 0.28f),
            accent = tint,
            strokeWidth = 1.8f,
        )
    }
}

@Composable
private fun StatusPill(card: RoutineCard, text: String, ink: CardInk, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val stands = card.status is RoutineStatus.StartsIn || (card.status is RoutineStatus.Left && card.featured)
    val ground = when {
        stands -> ink.own.copy(alpha = if (colors.isDark) 0.20f else 0.14f)
        card.allDone -> ink.own.copy(alpha = if (colors.isDark) 0.20f else 0.15f)
        else -> colors.tint
    }
    val tint = when {
        stands -> ink.own
        card.allDone -> RoutineCardColors.doneText(color = ink.own, theme = colors)
        else -> ink.muted
    }
    Row(
        modifier = modifier
            .clearAndSetSemantics {}
            .background(color = ground, shape = CircleShape)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (card.allDone) HpIcon(icon = HpUiIcons.CHECK, size = 14.dp, tint = tint, strokeWidth = 2.2f)
        BasicText(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = tint, lineHeightMultiple = 1.15f),
        )
    }
}

/** The Routine's window and how long it lasts, or *Any*. */
@Composable
internal fun CardTime(time: RoutineTime?, muted: Color, modifier: Modifier = Modifier) {
    val lasts = time?.let { durationText(it) }
    val isHuge = textScale() >= HUGE_TEXT
    Column(modifier = modifier.clearAndSetSemantics {}, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HpIcon(icon = HpUiIcons.CLOCK, size = 18.dp, tint = muted)
            Box(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
                ScaleDown {
                    BasicText(text = timeText(time = time, muted = muted), maxLines = 1, style = timeStyle(time))
                }
            }
            if (lasts != null && !isHuge) {
                Lasts(text = lasts, muted = muted, modifier = Modifier.padding(start = 8.dp).widthIn(max = 96.dp))
            }
        }
        if (lasts != null && isHuge) Lasts(text = lasts, muted = muted, modifier = Modifier.padding(start = 26.dp))
    }
}

@Composable
private fun timeStyle(time: RoutineTime?): TextStyle = HpType.display(
    sizeSp = 24f,
    weight = FontWeight.SemiBold,
    color = HpTheme.colors.ink,
    letterSpacingSp = if (time == null) -0.4f else -0.5f,
    // The dash between two times is set in a taller line.
    lineHeightMultiple = if (time?.end == null) TIME_LINE else RANGE_LINE,
)

@Composable
private fun Lasts(text: String, muted: Color, modifier: Modifier) {
    BasicText(
        text = text,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = HpType.body(
            sizeSp = 14f,
            weight = FontWeight.Medium,
            color = muted,
            lineHeightMultiple = HpType.INHERITED_LINE,
            tabular = true,
        ),
    )
}

/** "6:30 – 8:00 AM"; AM or PM once when both ends share it (`formatRoutineTimeRange`). */
@Composable
private fun timeText(time: RoutineTime?, muted: Color): AnnotatedString {
    if (time == null) return AnnotatedString(stringResource(R.string.today_routine_any))
    val is24Hour = isPhone24HourFormat(LocalContext.current)
    val (start, startHalf) = clockParts(minute = time.start.minuteOfDay, is24Hour = is24Hour)
    val end = time.end?.let { clockParts(minute = it.minuteOfDay, is24Hour = is24Hour) }
    val small = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = muted).toSpanStyle()
    val dash = SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.Normal, color = muted, letterSpacing = 0.sp)
    return buildAnnotatedString {
        append(start)
        if (startHalf != null && startHalf != end?.second) half(startHalf, small)
        if (end == null) return@buildAnnotatedString
        withStyle(dash) {
            append(' ')
            append('–')
            append(' ')
        }
        append(end.first)
        end.second?.let { half(it, small) }
    }
}

private fun AnnotatedString.Builder.half(name: String, style: SpanStyle) {
    withStyle(style) {
        append(' ')
        append(name)
    }
}

/** "6:30" and "AM", or "06:30" alone on a 24-hour phone. */
private fun clockParts(minute: Int, is24Hour: Boolean): Pair<String, String?> {
    val written = formatMinutesOfDay(minutesOfDay = minute, is24Hour = is24Hour)
    return written.substringBefore(' ') to written.substringAfter(' ', missingDelimiterValue = "").ifEmpty { null }
}
