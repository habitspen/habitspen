package com.habitspen.feature.stats.tiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.groupDigits
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.figures.StatsTiles
import com.habitspen.feature.stats.page.CountUp
import com.habitspen.feature.stats.page.isLargeText
import kotlin.math.abs

private val TILE_RADIUS = 22.dp
private val TILE_HEIGHT = 118.dp
private const val COUNT_MS = 700
private const val LABEL_ALPHA = 0.72f
private const val BELOW_ALPHA = 0.74f
private const val MINUS = "\u2212"
private const val NONE = "\u2013"

/** What one tile says. */
@Immutable
private data class TileWords(
    val label: String,
    val value: Int?,
    val unit: String,
    val below: String,
    val spoken: String,
    /** Better or worse than before; null is neither. */
    val isUp: Boolean? = null,
)

/** The four tiles, two by two (S-01). */
@Composable
internal fun StatTiles(tiles: StatsTiles, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        TileRow {
            Tile(todayWords(tiles), isReversed = true, modifier = Modifier.weight(1f).fillMaxHeight())
            Tile(weekWords(tiles), modifier = Modifier.weight(1f).fillMaxHeight())
        }
        TileRow {
            Tile(monthWords(tiles), modifier = Modifier.weight(1f).fillMaxHeight())
            Tile(streakWords(tiles), modifier = Modifier.weight(1f).fillMaxHeight())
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
private fun todayWords(tiles: StatsTiles): TileWords {
    val today = tiles.today
    val done = groupDigits(today.complete)
    val due = groupDigits(today.due)
    val score = today.score
    return TileWords(
        label = stringResource(R.string.stats_today),
        value = score,
        unit = "",
        below = if (score == null) {
            stringResource(R.string.stats_nothing_due)
        } else {
            stringResource(R.string.stats_done_of, done, due)
        },
        spoken = if (score == null) {
            stringResource(R.string.stats_today_spoken_nothing)
        } else {
            stringResource(R.string.stats_today_spoken, score, done, due)
        },
    )
}

@Composable
private fun weekWords(tiles: StatsTiles): TileWords {
    val change = tiles.weekChange
    val below = when (change) {
        null -> stringResource(R.string.stats_week_days)
        0 -> stringResource(R.string.stats_week_change, "0")
        else -> stringResource(R.string.stats_week_change, (if (change > 0) "+" else MINUS) + abs(change))
    }
    return average(
        label = R.string.stats_week,
        value = tiles.week,
        below = below,
        isUp = change?.takeIf { it != 0 }?.let { it > 0 },
    )
}

@Composable
private fun monthWords(tiles: StatsTiles): TileWords = average(
    label = R.string.stats_month,
    value = tiles.month,
    below = stringResource(R.string.stats_month_days),
    isUp = null,
)

@Composable
private fun average(label: Int, value: Int?, below: String, isUp: Boolean?): TileWords {
    val name = stringResource(label)
    val said = if (value == null) stringResource(R.string.stats_none) else stringResource(R.string.stats_percent, value)
    return TileWords(
        label = name,
        value = value,
        unit = if (value == null) "" else stringResource(R.string.stats_percent_sign),
        below = below,
        spoken = stringResource(R.string.stats_tile_spoken, name, said),
        isUp = isUp,
    )
}

@Composable
private fun streakWords(tiles: StatsTiles): TileWords {
    val streak = tiles.longest
    val name = stringResource(R.string.stats_longest)
    val said = if (streak == null) {
        stringResource(R.string.stats_none)
    } else {
        pluralStringResource(id = R.plurals.stats_streak_spoken, count = streak.days, streak.days, streak.name)
    }
    return TileWords(
        label = name,
        value = streak?.days,
        unit = streak?.let { pluralStringResource(id = R.plurals.stats_day_unit, count = it.days) }.orEmpty(),
        below = streak?.name ?: stringResource(R.string.stats_no_streak),
        spoken = stringResource(R.string.stats_tile_spoken, name, said),
    )
}

@Composable
private fun Tile(words: TileWords, modifier: Modifier = Modifier, isReversed: Boolean = false) {
    val colors = HpTheme.colors
    val ink = if (isReversed) colors.reverseInk else colors.ink
    val surface = if (isReversed) {
        val shape = RoundedCornerShape(TILE_RADIUS)
        val filled = Modifier.background(colors.reverse, shape)
        if (colors.isGlass) filled.border(1.dp, colors.raisedBorder, shape) else filled
    } else {
        Modifier.hpSurface(colors, TILE_RADIUS, colors.card)
    }
    // Large text needs a third line in half a screen's width.
    val lines = if (isLargeText()) 3 else 2
    Column(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = words.spoken }
            .then(surface)
            .heightIn(min = TILE_HEIGHT)
            .padding(start = 16.dp, end = 16.dp, top = 15.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = words.label,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.SemiBold,
                color = if (isReversed) ink.copy(alpha = LABEL_ALPHA) else colors.muted,
                lineHeightMultiple = 1.2f,
            ),
        )
        TileNumber(words, ink = ink, unitInk = if (isReversed) colors.accent else colors.accentText)
        BasicText(
            text = words.below,
            maxLines = lines,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 14f,
                color = belowInk(words.isUp, isReversed, ink),
                lineHeightMultiple = 1.25f,
            ),
        )
    }
}

@Composable
private fun belowInk(isUp: Boolean?, isReversed: Boolean, ink: Color): Color = when {
    isReversed -> ink.copy(alpha = BELOW_ALPHA)
    isUp == true -> HpTheme.colors.good
    isUp == false -> HpTheme.colors.destructive
    else -> HpTheme.colors.muted
}

@Composable
private fun TileNumber(words: TileWords, ink: Color, unitInk: Color) {
    val number = HpType.display(sizeSp = 34f, color = ink, letterSpacingSp = -1f, lineHeightMultiple = 1.05f)
    Row(modifier = Modifier.padding(vertical = HpSpace.S)) {
        if (words.value == null) {
            BasicText(text = NONE, style = number, modifier = Modifier.alignByBaseline())
        } else {
            CountUp(value = words.value, style = number, durationMs = COUNT_MS, modifier = Modifier.alignByBaseline())
        }
        if (words.unit.isNotEmpty()) {
            BasicText(
                text = words.unit,
                maxLines = 1,
                style = HpType.display(sizeSp = 16f, color = unitInk, lineHeightMultiple = 1.05f),
                modifier = Modifier.alignByBaseline().padding(start = 2.dp),
            )
        }
    }
}
