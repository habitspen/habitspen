package com.habitspen.feature.stats.habit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.groupDigits
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.page.CountUp
import com.habitspen.feature.stats.page.statTile

private val TILE_HEIGHT = 144.dp
private const val TILE_LINE = 1.25f
private const val UNLIT_FLAME = 0.4f
private const val FLAME_FILL = 0.28f
private const val COUNT_MS = 700
private const val LABEL_ALPHA = 0.72f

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
private fun TileRow(content: @Composable RowScope.() -> Unit) {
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
    val number = words.number?.let(::groupDigits) ?: stringResource(R.string.habit_no_figure)
    // A unit of days brings its own space; a percent sign has none.
    val spoken = "${words.label}: $number${words.unit}, ${words.below}"
    // At least this tall times the phone's text size.
    val height = TILE_HEIGHT * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            // The height counts the edge, so it comes before it.
            .heightIn(min = height)
            .statTile(colors, isReversed)
            .padding(HpSpace.L),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(
                text = words.label,
                maxLines = 2,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = faint,
                    lineHeightMultiple = TILE_LINE,
                ),
                modifier = Modifier.weight(1f),
            )
            words.flame?.let { StreakMark(lit = it, faint = faint) }
        }
        TileNumber(words, ink = ink, unitInk = if (isReversed) colors.accent else colors.accentText)
        BasicText(
            text = words.below,
            maxLines = 2,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Medium,
                color = faint,
                lineHeightMultiple = TILE_LINE,
            ),
        )
    }
}

/** A streak's flame on its tile: a plain icon, filled faintly while the streak runs. */
@Composable
private fun StreakMark(lit: Boolean, faint: Color) {
    val accent = HpTheme.colors.accent
    HpIcon(
        icon = HpHabitIcons.FLAME,
        size = 18.dp,
        active = lit,
        tint = if (lit) accent else faint.copy(alpha = faint.alpha * UNLIT_FLAME),
        fillColor = accent.copy(alpha = FLAME_FILL),
        accent = accent,
    )
}

@Composable
private fun TileNumber(words: TileWords, ink: Color, unitInk: Color) {
    val style = HpType.display(sizeSp = 34f, color = ink, letterSpacingSp = -0.8f, lineHeightMultiple = 1.05f)
    Row(modifier = Modifier.padding(top = 10.dp, bottom = 6.dp)) {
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
                style = HpType.display(
                    sizeSp = 18f,
                    color = unitInk,
                    letterSpacingSp = -0.2f,
                    lineHeightMultiple = 1.05f,
                ),
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}
