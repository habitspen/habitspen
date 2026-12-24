package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpFlame
import com.habitspen.core.designsystem.controls.HpPillButton
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.dayMonthYearLong
import com.habitspen.core.model.groupDigits
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.logLabel
import com.habitspen.core.ui.weightLabel
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.page.CountUp
import java.time.LocalDate

private val BADGE = 56.dp
private val TILE_RADIUS = 22.dp
private val TILE_HEIGHT = 144.dp
private val CHIP_RADIUS = 16.dp
private val CHIP_HEIGHT = 32.dp
private const val BADGE_FILL = 0.16f
private const val ICON_FILL = 0.24f
private const val COUNT_MS = 700
private const val LABEL_ALPHA = 0.72f

/** The habit's badge, name, what it is, its Routines and, when archived, the way back (H-01). */
@Composable
internal fun HabitHead(header: HabitHeader, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(
        modifier = modifier.fillMaxWidth().padding(top = HpSpace.L, bottom = HpSpace.L),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // The badge and the name share a line, as they do in today's app.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Badge(header)
            Name(header.name, Modifier.weight(1f))
        }
        if (header.description.isNotEmpty()) {
            BasicText(
                text = header.description,
                style = HpType.body(sizeSp = 16f, color = colors.muted, lineHeightMultiple = 1.45f)
                    .forName(header.description),
            )
        }
        BasicText(
            text = metaLine(header),
            style = HpType.body(sizeSp = 15f, weight = FontWeight.SemiBold, color = colors.muted),
        )
        if (header.routines.isNotEmpty()) Chips(header.routines)
        header.archivedOn?.let { Archived(name = header.name, archivedOn = it, onRestore = onRestore) }
    }
}

/** When it was put away, and the way back. */
@Composable
private fun Archived(name: String, archivedOn: LocalDate, onRestore: () -> Unit) {
    val colors = HpTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HpSpace.XS)
            .hpSurface(colors, TILE_RADIUS, colors.card)
            .padding(start = HpSpace.L, end = HpSpace.M, top = HpSpace.M, bottom = HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HpIcon(icon = HpUiIcons.ARCHIVE, size = 20.dp, tint = colors.muted)
        BasicText(
            text = stringResource(R.string.habit_archived, dayMonthYearLong(archivedOn)),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink),
            modifier = Modifier.weight(1f),
        )
        HpPillButton(
            label = stringResource(R.string.habit_restore),
            onClick = onRestore,
            primary = false,
            compact = true,
            spoken = stringResource(R.string.habit_restore_spoken, name),
        )
    }
}

@Composable
private fun Badge(header: HabitHeader) {
    val color = HabitColors.forHabit(header.color, HpTheme.colors.isDark).color
    Box(
        modifier = Modifier
            .size(BADGE)
            .background(color.copy(alpha = BADGE_FILL), RoundedCornerShape(18.dp))
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveHabitIcon(icon = header.icon, kind = header.kind, color = header.color),
            size = 28.dp,
            active = true,
            tint = color,
            fillColor = color.copy(alpha = ICON_FILL),
            accent = color,
        )
    }
}

private const val FULL_STOP = "."

/** The name with an accent full stop, as page titles have. */
@Composable
private fun Name(name: String, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val words = buildAnnotatedString {
        append(name)
        withStyle(SpanStyle(color = colors.accent)) { append(FULL_STOP) }
    }
    BasicText(
        text = words,
        style = HpType.display(sizeSp = 36f, color = colors.ink, lineHeightMultiple = 1.15f).forName(name),
        modifier = modifier.semantics {
            heading()
            contentDescription = name
        },
    )
}

/** *"Every day · Check-off · High importance · Reminder 07:30 · Since 25 November 2026"*. */
@Composable
private fun metaLine(header: HabitHeader): String {
    val reminder = header.reminder?.let { stringResource(R.string.habit_reminder, clockText(it)) }
    return listOfNotNull(
        daysText(header.weekdays),
        logLabel(header.kind),
        stringResource(R.string.habit_importance, weightLabel(header.importance)),
        reminder,
        stringResource(R.string.habit_since, dayMonthYearLong(header.since)),
    ).joinToString(" · ")
}

@Composable
private fun Chips(routines: List<RoutineChip>) {
    val colors = HpTheme.colors
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        for (routine in routines) {
            Row(
                modifier = Modifier
                    .hpSurface(colors, CHIP_RADIUS, colors.card)
                    .heightIn(min = CHIP_HEIGHT)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                val color = HabitColors.forRoutine(routine.color, colors.isDark).color
                Box(Modifier.size(7.dp).background(color, CircleShape))
                BasicText(
                    text = routine.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.ink)
                        .forName(routine.name),
                )
            }
        }
    }
}

/** What one tile says. */
private class TileWords(
    val label: String,
    val number: Int?,
    val unit: String,
    val below: String,
    /** Set on the two streaks, which have a flame: true when it is lit. */
    val flame: Boolean? = null,
)

/** The four figures, two by two (H-02). */
@Composable
internal fun HabitTiles(header: HabitHeader, figures: HabitFigures, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(bottom = HpSpace.XL),
        verticalArrangement = Arrangement.spacedBy(HpSpace.M),
    ) {
        TileRow {
            Tile(currentWords(figures), isReversed = true, modifier = Modifier.weight(1f).fillMaxHeight())
            Tile(bestWords(figures), modifier = Modifier.weight(1f).fillMaxHeight())
        }
        val isPercent = header.kind == HabitKind.PERCENT
        TileRow {
            Tile(monthWords(figures, isPercent), modifier = Modifier.weight(1f).fillMaxHeight())
            Tile(totalWords(figures, isPercent), modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

@Composable
private fun TileRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        content = content,
    )
}

@Composable
private fun currentWords(figures: HabitFigures): TileWords = streakWords(
    label = stringResource(R.string.habit_current),
    days = figures.current,
    below = stringResource(if (figures.current > 0) R.string.habit_running else R.string.habit_no_streak),
)

@Composable
private fun bestWords(figures: HabitFigures): TileWords = streakWords(
    label = stringResource(R.string.habit_best),
    days = figures.best,
    below = stringResource(R.string.habit_all_time),
)

/** A streak of no days is a dash, not a nought. */
@Composable
private fun streakWords(label: String, days: Int, below: String): TileWords = TileWords(
    label = label,
    number = days.takeIf { it > 0 },
    unit = if (days > 0) pluralStringResource(id = R.plurals.habit_day_unit, count = days) else "",
    below = below,
    flame = days > 0,
)

@Composable
private fun monthWords(figures: HabitFigures, isPercent: Boolean): TileWords {
    val month = figures.month
    val below = when {
        month == null -> R.string.habit_not_due_month
        isPercent -> R.string.habit_average_due
        else -> R.string.habit_share_due
    }
    return TileWords(
        label = stringResource(if (isPercent) R.string.habit_month_average else R.string.habit_month_completion),
        number = month,
        unit = if (month == null) "" else "%",
        below = stringResource(below),
    )
}

@Composable
private fun totalWords(figures: HabitFigures, isPercent: Boolean): TileWords = TileWords(
    label = stringResource(if (isPercent) R.string.habit_days_progress else R.string.habit_days_done),
    number = figures.total,
    unit = pluralStringResource(id = R.plurals.habit_day_unit, count = figures.total),
    below = stringResource(R.string.habit_logged_all),
)

@Composable
private fun Tile(words: TileWords, modifier: Modifier = Modifier, isReversed: Boolean = false) {
    val colors = HpTheme.colors
    val ink = if (isReversed) colors.reverseInk else colors.ink
    val faint = if (isReversed) ink.copy(alpha = LABEL_ALPHA) else colors.muted
    val surface = if (isReversed) {
        val shape = RoundedCornerShape(TILE_RADIUS)
        val filled = Modifier.background(colors.reverse, shape)
        if (colors.isGlass) filled.border(1.dp, colors.raisedBorder, shape) else filled
    } else {
        Modifier.hpSurface(colors, TILE_RADIUS, colors.card)
    }
    val number = words.number?.let(::groupDigits) ?: stringResource(R.string.habit_no_figure)
    val spoken = "${words.label}: $number ${words.unit}, ${words.below}"
    // At least this tall times the phone's text size.
    val height = TILE_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .then(surface)
            .heightIn(min = height)
            .padding(HpSpace.L),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = words.label,
                maxLines = 2,
                style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = faint),
                modifier = Modifier.weight(1f),
            )
            words.flame?.let { HpFlame(lit = it, size = 18.dp) }
        }
        TileNumber(words, ink = ink, unitInk = if (isReversed) colors.accent else colors.accentText)
        BasicText(text = words.below, maxLines = 2, style = HpType.body(sizeSp = 14f, color = faint))
    }
}

@Composable
private fun TileNumber(words: TileWords, ink: Color, unitInk: Color) {
    val style = HpType.display(sizeSp = 34f, color = ink, letterSpacingSp = -1f, lineHeightMultiple = 1.05f)
    Row(modifier = Modifier.padding(vertical = HpSpace.S)) {
        val number = words.number
        if (number == null) {
            val none = stringResource(R.string.habit_no_figure)
            BasicText(text = none, style = style, modifier = Modifier.alignByBaseline())
        } else {
            CountUp(value = number, style = style, durationMs = COUNT_MS, modifier = Modifier.alignByBaseline())
        }
        if (words.unit.isNotEmpty()) {
            BasicText(
                text = words.unit,
                maxLines = 1,
                style = HpType.display(sizeSp = 18f, color = unitInk, lineHeightMultiple = 1.05f),
                modifier = Modifier.alignByBaseline().padding(start = 3.dp),
            )
        }
    }
}
