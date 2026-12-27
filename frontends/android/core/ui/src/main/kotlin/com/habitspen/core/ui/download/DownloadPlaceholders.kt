package com.habitspen.core.ui.download

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpTopHighlight

private const val PULSE_MS = 1_150
private const val DIMMEST = 0.48f
private const val SWING = 0.52f
private const val HALF = 0.5f
private const val STRONG_DARK = 0.8f
private const val SOFT_DARK = 0.45f
private const val STRONG_LIGHT = 0.78f
private const val SOFT_LIGHT = 0.48f
private const val TILES_BESIDE = 2
private const val HABIT_ROWS = 4
private const val ROUTINE_ROWS = 3
private const val STOPS = 2
private const val DAYS = 3
private const val FIGURE_ROWS = 2
private const val FIGURES_BESIDE = 2
private const val WEEKS = 5
private const val WEEKDAYS = 7

/** A bar or a block is rounded by this unless it says otherwise. */
private val ROUNDED = 8.dp

/** A circle or a pill. */
private val PILL = 99.dp

/** Which of the real rows the grey ones stand in for. */
public enum class DownloadShape {
    /** A Routine card, its dots and three Tiles. */
    TODAY,

    /** Rows of the Habits pane. */
    TILES_HABITS,

    /** Rows of the Routines pane. */
    TILES_ROUTINES,

    /** Today's timeline under the two panes. */
    TIMELINE,

    /** Days of the Journal. */
    JOURNAL,

    /** The figures, the month and the chart. */
    STATS,
}

/**
 * Grey shapes of the rows to come, pulsing gently, where a tab has nothing to show yet
 * (`hp_skeleton.dart`). A screen reader passes them by.
 */
@Composable
public fun DownloadPlaceholder(shape: DownloadShape, modifier: Modifier = Modifier) {
    val pulse = pulse()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = DIMMEST + SWING * pulse.value }
            .clearAndSetSemantics {},
    ) {
        when (shape) {
            DownloadShape.TODAY -> TodayShapes()
            DownloadShape.TILES_HABITS -> HabitRows()
            DownloadShape.TILES_ROUTINES -> RoutineRows()
            DownloadShape.TIMELINE -> Timeline()
            DownloadShape.JOURNAL -> JournalDays()
            DownloadShape.STATS -> StatsShapes()
        }
    }
}

@Composable
private fun pulse(): State<Float> {
    val motion = HpTheme.motion
    return if (motion.isFull) {
        rememberInfiniteTransition(label = "DownloadPulse")
            .animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = motion.swing(PULSE_MS),
                label = "DownloadPulseAlpha",
            )
    } else {
        remember { mutableFloatStateOf(HALF) }
    }
}

private fun tone(colors: HpColors, isStrong: Boolean): Color = if (colors.isDark) {
    lerp(start = colors.raised, stop = colors.lineStrong, fraction = if (isStrong) STRONG_DARK else SOFT_DARK)
} else {
    lerp(start = colors.tint, stop = colors.line, fraction = if (isStrong) STRONG_LIGHT else SOFT_LIGHT)
}

@Composable
private fun Block(width: Dp, height: Dp, corners: Dp = ROUNDED, isStrong: Boolean = false) {
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .background(color = tone(HpTheme.colors, isStrong), shape = RoundedCornerShape(corners)),
    )
}

@Composable
private fun WideBlock(height: Dp, modifier: Modifier = Modifier, corners: Dp = ROUNDED) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(color = tone(HpTheme.colors, isStrong = false), shape = RoundedCornerShape(corners)),
    )
}

/** A strong name over a soft line. */
@Composable
private fun TwoLines(name: Dp, line: Dp, modifier: Modifier = Modifier, nameHeight: Dp = 16.dp, gap: Dp = 7.dp) {
    Column(modifier = modifier) {
        Block(width = name, height = nameHeight, isStrong = true)
        Spacer(modifier = Modifier.height(gap))
        Block(width = line, height = 12.dp)
    }
}

@Composable
private fun SkeletonCard(
    modifier: Modifier = Modifier,
    corners: Dp = 20.dp,
    padding: Dp = 14.dp,
    minHeight: Dp = 0.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(corners)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight)
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpTopHighlight(colors.hairTopHighlight, corners)
            .hpInsideEdge()
            .padding(padding),
        content = content,
    )
}

@Composable
private fun LeadingRow(icon: Dp, corners: Dp, content: @Composable RowScope.() -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Block(width = icon, height = icon, corners = corners, isStrong = true)
        Spacer(modifier = Modifier.width(12.dp))
        content()
    }
}

@Composable
private fun TodayShapes() {
    SkeletonCard(corners = 24.dp, padding = 16.dp, minHeight = 164.dp) {
        LeadingRow(icon = 44.dp, corners = 13.dp) {
            TwoLines(name = 130.dp, line = 84.dp, nameHeight = 18.dp, gap = 6.dp, modifier = Modifier.weight(1f))
            Block(width = 66.dp, height = 26.dp, corners = PILL)
        }
        Spacer(modifier = Modifier.height(20.dp))
        Block(width = 170.dp, height = 22.dp, isStrong = true)
        Spacer(modifier = Modifier.height(20.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Block(width = 92.dp, height = 14.dp)
            Block(width = 78.dp, height = 14.dp)
        }
    }
    Spacer(modifier = Modifier.height(12.dp))
    Dots()
    Spacer(modifier = Modifier.height(24.dp))
    TileRow(isWide = true)
    Spacer(modifier = Modifier.height(12.dp))
    TileRow(isWide = false)
    Spacer(modifier = Modifier.height(12.dp))
    TileRow(isWide = false)
}

@Composable
private fun Dots() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        Block(width = 18.dp, height = 7.dp, corners = PILL, isStrong = true)
        Block(width = 7.dp, height = 7.dp, corners = PILL)
        Block(width = 7.dp, height = 7.dp, corners = PILL)
    }
}

/** One wide Tile, or two beside each other. */
@Composable
private fun TileRow(isWide: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(if (isWide) 1 else TILES_BESIDE) { TileCard(isWide = isWide, modifier = Modifier.weight(1f)) }
    }
}

@Composable
private fun TileCard(isWide: Boolean, modifier: Modifier = Modifier) {
    SkeletonCard(modifier = modifier, corners = 22.dp, minHeight = if (isWide) 114.dp else 138.dp) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Block(width = 36.dp, height = 36.dp, corners = 11.dp, isStrong = true)
            Block(width = 32.dp, height = 32.dp, corners = PILL)
        }
        Spacer(modifier = Modifier.height(14.dp))
        TwoLines(name = if (isWide) 168.dp else 94.dp, line = if (isWide) 112.dp else 66.dp, gap = 8.dp)
    }
}

@Composable
private fun HabitRows() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(HABIT_ROWS) { i ->
            SkeletonCard {
                LeadingRow(icon = 40.dp, corners = 12.dp) {
                    TwoLines(
                        name = if (i % 2 == 0) 140.dp else 112.dp,
                        line = if (i % 2 == 0) 96.dp else 124.dp,
                        modifier = Modifier.weight(1f),
                    )
                    Block(width = 52.dp, height = 24.dp, corners = PILL)
                }
            }
        }
    }
}

@Composable
private fun RoutineRows() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(ROUTINE_ROWS) { i ->
            SkeletonCard {
                LeadingRow(icon = 42.dp, corners = 13.dp) {
                    TwoLines(name = if (i == 0) 128.dp else 104.dp, line = 148.dp)
                }
            }
        }
    }
}

@Composable
private fun Timeline() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(STOPS) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(modifier = Modifier.width(62.dp), contentAlignment = Alignment.CenterEnd) {
                    Block(width = 46.dp, height = 16.dp, isStrong = true)
                }
                Block(width = 16.dp, height = 16.dp, corners = PILL, isStrong = true)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Block(width = 118.dp, height = 16.dp, isStrong = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Block(width = 96.dp, height = 34.dp, corners = PILL)
                        Block(width = 112.dp, height = 34.dp, corners = PILL)
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalDays() {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(DAYS) { i -> JournalDay(number = i) }
    }
}

/** A date over one entry's card; the three differ a little, as real days do. */
@Composable
private fun JournalDay(number: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Block(width = if (number == 0) 124.dp else 156.dp, height = 16.dp, isStrong = true)
        SkeletonCard(corners = 22.dp, padding = 16.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Block(width = 48.dp, height = 13.dp)
                Block(width = 62.dp, height = 22.dp, corners = PILL)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Block(width = if (number == 1) 168.dp else 210.dp, height = 17.dp, isStrong = true)
            Spacer(modifier = Modifier.height(10.dp))
            WideBlock(height = 13.dp)
            Spacer(modifier = Modifier.height(7.dp))
            Block(width = if (number == 0) 220.dp else 180.dp, height = 13.dp)
        }
    }
}

@Composable
private fun StatsShapes() {
    repeat(FIGURE_ROWS) { row ->
        if (row > 0) Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(FIGURES_BESIDE) {
                SkeletonCard(modifier = Modifier.weight(1f), corners = 22.dp, padding = 16.dp, minHeight = 104.dp) {
                    Block(width = 72.dp, height = 13.dp)
                    Spacer(modifier = Modifier.height(30.dp))
                    Block(width = 64.dp, height = 28.dp, isStrong = true)
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
    MonthCard()
    Spacer(modifier = Modifier.height(16.dp))
    SkeletonCard(corners = 24.dp, padding = 16.dp) {
        Block(width = 112.dp, height = 18.dp, isStrong = true)
        Spacer(modifier = Modifier.height(14.dp))
        WideBlock(height = 148.dp, corners = 14.dp)
    }
}

@Composable
private fun MonthCard() {
    SkeletonCard(corners = 24.dp, padding = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Block(width = 120.dp, height = 18.dp, isStrong = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Block(width = 34.dp, height = 34.dp, corners = PILL)
                Block(width = 34.dp, height = 34.dp, corners = PILL)
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(WEEKS) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(WEEKDAYS) { WideBlock(height = 30.dp, corners = 9.dp, modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}
