package com.habitspen.feature.stats.completion

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpRaisedButton
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.figures.CompletionRow

private const val GROW_MS = 560
private const val ROW_PRESSED = 0.98f
private const val FLAME_BOX = 24f

// The small filled flame of `_FilledFlamePainter`, on a 24 by 24 grid.
private const val FLAME =
    "M12 23c-4.4 0-8-3-8-7.5 0-4 2.5-6.3 4-8.3.3 2.3 1.3 3.3 2.7 3.6-.7-3.3-.3-6.6 1.3-9.8 " +
        "2.3 4.3 8 7.3 8 14.5 0 4.5-3.6 7.5-8 7.5z"

/** The heading of **Completion by habit**, the top of its card. */
@Composable
internal fun CompletionHeading(days: Int, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(modifier = modifier.padding(start = HpSpace.L, end = HpSpace.L, top = 18.dp, bottom = 10.dp)) {
        BasicText(
            text = stringResource(R.string.stats_completion_title, days),
            style = HpType.heading(sizeSp = 20f, color = colors.ink, letterSpacingSp = -0.3f),
        )
        BasicText(
            text = stringResource(R.string.stats_completion_line),
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            modifier = Modifier.padding(top = HpSpace.XS),
        )
    }
}

/** What the card holds when every habit is archived. */
@Composable
internal fun AllArchived(onManage: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(horizontal = HpSpace.L).padding(bottom = 6.dp)) {
        BasicText(
            text = stringResource(R.string.stats_all_archived),
            style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted),
        )
        HpRaisedButton(onClick = onManage, modifier = Modifier.padding(top = 10.dp)) {
            BasicText(
                text = stringResource(R.string.stats_manage_habits),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = HpTheme.colors.ink),
            )
        }
    }
}

/** One habit: its name and share, a bar in its colour, and its streak. A tap opens its page. */
@Composable
internal fun HabitCompletion(row: CompletionRow, hasLine: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val habit = HabitColors.forHabit(row.color, colors.isDark).color
    val streak = streakWords(row)
    val below = belowWords(row, streak)
    val spoken = spokenWords(row, streak)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onOpen, pressedScale = ROW_PRESSED)
            .clearAndSetSemantics {
                contentDescription = spoken
                onClick {
                    onOpen()
                    true
                }
            }
            .padding(horizontal = HpSpace.L),
    ) {
        if (hasLine) Box(Modifier.fillMaxWidth().height(1.dp).background(colors.line))
        CompletionHead(row, modifier = Modifier.padding(top = HpSpace.M))
        GrowingBar(percent = row.percent ?: 0, color = habit, modifier = Modifier.padding(top = HpSpace.S))
        Row(
            modifier = Modifier.padding(top = HpSpace.S, bottom = HpSpace.M),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Flame(color = if (row.current > 0) colors.accent else colors.muted)
            BasicText(
                text = below,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/**
 * A habit's dot, name and share. Name and share take equal halves of what the dot and the gaps
 * leave, and the share starts where its half starts, as in today's app.
 */
@Composable
internal fun CompletionHead(row: CompletionRow, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val habit = HabitColors.forHabit(row.color, colors.isDark).color
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(habit, CircleShape))
        Spacer(Modifier.width(10.dp))
        BasicText(
            text = row.name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.SemiBold, color = colors.ink).forName(row.name),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        ScaleDown(Modifier.weight(1f, fill = false)) { Share(row) }
    }
}

@Composable
private fun Share(row: CompletionRow) {
    val colors = HpTheme.colors
    val percent = row.percent
    val text = when {
        percent == null -> stringResource(R.string.stats_not_due)
        row.isPercent -> stringResource(R.string.stats_average_short, percent)
        else -> stringResource(R.string.stats_percent, percent)
    }
    val style = if (percent == null) {
        HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted)
    } else {
        HpType.display(sizeSp = 17f, color = colors.ink)
    }
    BasicText(text = text, maxLines = 1, style = style)
}

@Composable
private fun streakWords(row: CompletionRow): String = when {
    row.current > 0 -> stringResource(R.string.stats_streak_best, groupDigits(row.current), groupDigits(row.best))
    row.best > 0 -> stringResource(R.string.stats_no_streak_best, groupDigits(row.best))
    else -> stringResource(R.string.stats_no_streak_yet)
}

/** A percentage habit names its 30 days, since its share doesn't follow the range. */
@Composable
private fun belowWords(row: CompletionRow, streak: String): String {
    val percent = row.percent
    return when {
        !row.isPercent -> streak
        percent == null -> stringResource(R.string.stats_percent_habit_not_due, streak)
        else -> stringResource(R.string.stats_percent_habit, percent, streak)
    }
}

@Composable
private fun spokenWords(row: CompletionRow, streak: String): String {
    val percent = row.percent
    val share = when {
        percent == null -> stringResource(R.string.stats_day_not_due)
        row.isPercent -> stringResource(R.string.stats_average_spoken, percent)
        else -> stringResource(R.string.stats_percent, percent)
    }
    return stringResource(R.string.stats_habit_spoken, row.name, share, streak)
}

/** A bar of 8 dp that grows to [percent] when it is first shown and when the figure changes. */
@Composable
internal fun GrowingBar(percent: Int, color: Color, modifier: Modifier = Modifier) {
    val track = HpTheme.colors.line
    val fraction = grown(percent / 100f, GROW_MS)
    Box(
        modifier = modifier.fillMaxWidth().height(8.dp).drawBehind {
            val corner = CornerRadius(size.height / 2)
            drawRoundRect(color = track, cornerRadius = corner)
            val width = size.width * fraction.value.coerceIn(minimumValue = 0f, maximumValue = 1f)
            if (width > 0f) drawRoundRect(color = color, size = Size(width, size.height), cornerRadius = corner)
        },
    )
}

@Composable
private fun grown(target: Float, durationMs: Int): State<Float> {
    var aim by remember { mutableStateOf(0f) }
    LaunchedEffect(target) {
        withFrameNanos {}
        aim = target
    }
    return animateFloatAsState(
        targetValue = aim,
        animationSpec = HpTheme.motion.slide(durationMs = durationMs, easing = HpEasing.EaseOut),
        label = "Bar",
    )
}

@Composable
private fun Flame(color: Color) {
    val path = remember { PathParser().parsePathString(FLAME).toPath() }
    Box(
        Modifier.size(13.dp).drawBehind {
            scale(scale = size.width / FLAME_BOX, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                drawPath(path, color)
            }
        },
    )
}
