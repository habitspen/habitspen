package com.habitspen.core.ui.tile

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpStreak
import com.habitspen.core.designsystem.controls.HpTickCircle
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.designsystem.theme.mixColors
import com.habitspen.core.model.HabitKind
import com.habitspen.core.ui.R
import com.habitspen.core.ui.ScaleDown
import kotlinx.coroutines.delay

private const val FULL = 100

/** A percentage that isn't saved by then goes back to the old one. */
private const val SAVED_WITHIN_MS = 1_000L
private const val COLOR_MS = 280
private const val DONE_TINT = 0.14f
private const val FULL_TINT = 0.09f
private const val ICON_FILL = 0.28f
private const val ICON_PRESSED = 0.90f
private const val NAME_LINE = 1.25f
private val WIDE_RADIUS = 20.dp
private val COMPACT_RADIUS = 22.dp
private val WIDE_MIN_HEIGHT = 64.dp
private val COMPACT_MIN_HEIGHT = 114.dp
private val ICON_BOX = 44.dp
private val SMALL_ICON_BOX = 36.dp
private val NARROW_SCREEN = 380.dp
private val NARROWEST_SCREEN = 340.dp

/** What the parts of a Tile need to know, worked out once. */
// Reason: it only bundles what every part of one Tile reads, so none of them takes the whole list.
@Suppress("LongParameterList")
internal class TileParts(
    val state: HabitTileState,
    val mode: TileMode,
    val actions: HabitTileActions,
    val color: Color,
    val percent: Int,
    val isDragging: Boolean,
    /** The finger let go, and the store hasn't answered yet. */
    val isSaving: Boolean,
    val onDrag: (Int) -> Unit,
    val onLetGo: (Int) -> Unit,
    val tick: TileTickLook,
) {
    private val done: Boolean = state.kind != HabitKind.PERCENT && state.complete
    private val full: Boolean = state.kind == HabitKind.PERCENT && percent >= FULL
    val slipped: Boolean = state.kind == HabitKind.AVOID && state.value == 0
    val isActive: Boolean = done || full
    val tint: Float = if (done) {
        DONE_TINT
    } else if (full) {
        FULL_TINT
    } else {
        0f
    }
    val locked: Boolean = mode != TileMode.LIVE
}

/**
 * A habit's Tile on Today (`TodayHabitTileCard` in `today_habit_grid.dart`): its icon, name and
 * streak, and what logs it: a circle, the Clean and Slip switch, or a percentage bar.
 */
@Composable
public fun HabitTile(
    state: HabitTileState,
    actions: HabitTileActions,
    modifier: Modifier = Modifier,
    mode: TileMode = TileMode.LIVE,
    tick: TileTickLook = TileTickLook.Plain,
) {
    val colors = HpTheme.colors
    var dragged by remember(state.id) { mutableStateOf<Int?>(null) }
    var letGo by remember(state.id, state.value) { mutableStateOf<Int?>(null) }
    LaunchedEffect(letGo) {
        if (letGo == null) return@LaunchedEffect
        delay(SAVED_WITHIN_MS)
        letGo = null
    }
    val parts = TileParts(
        state = state,
        mode = mode,
        actions = actions,
        color = HabitColors.forHabit(color = state.color, isDark = colors.isDark).color,
        percent = dragged ?: letGo ?: state.value ?: 0,
        isDragging = dragged != null,
        isSaving = letGo != null,
        onDrag = { dragged = it },
        onLetGo = {
            letGo = it
            dragged = null
            actions.onSetValue(state.id, it)
        },
        tick = tick,
    )
    val radius = if (state.wide) WIDE_RADIUS else COMPACT_RADIUS
    val background = animateColorAsState(
        targetValue = mixColors(start = colors.headerSurface, stop = parts.color, fraction = parts.tint),
        animationSpec = HpTheme.motion.fade(durationMs = COLOR_MS, easing = HpEasing.EaseSlide),
        label = "HabitTileBackground",
    )
    val stripes = colors.tint.takeIf { parts.slipped }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (mode == TileMode.GHOST) Modifier.clearAndSetSemantics {} else Modifier)
            .drawBehind { drawTile(color = background.value, stripes = stripes, radius = radius.toPx()) }
            .border(width = 1.dp, color = colors.hairBorder, shape = RoundedCornerShape(radius))
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = radius)
            .defaultMinSize(minHeight = if (state.wide) WIDE_MIN_HEIGHT else COMPACT_MIN_HEIGHT)
            // The border takes its own room beside the 12 dp.
            .padding(13.dp),
        contentAlignment = if (state.wide) Alignment.Center else Alignment.TopStart,
    ) {
        if (state.wide) WideTile(parts) else CompactTile(parts)
    }
}

private fun DrawScope.drawTile(color: Color, stripes: Color?, radius: Float) {
    drawRoundRect(color = color, cornerRadius = CornerRadius(radius))
    if (stripes == null) return
    val card = RoundRect(
        left = 0f,
        top = 0f,
        right = size.width,
        bottom = size.height,
        cornerRadius = CornerRadius(radius),
    )
    clipPath(Path().apply { addRoundRect(card) }) {
        val step = 13.dp.toPx()
        var x = -size.height
        while (x < size.width + size.height) {
            drawLine(
                color = stripes,
                start = Offset(x = x, y = 0f),
                end = Offset(x = x - size.height, y = size.height),
                strokeWidth = 5.dp.toPx(),
            )
            x += step
        }
    }
}

@Composable
private fun WideTile(parts: TileParts) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Name, streak and percent are one stop for a screen reader, as in today's app.
        Row(modifier = Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
            TileIcon(parts = parts, box = ICON_BOX)
            Column(
                modifier = Modifier.weight(1f).padding(start = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                TileName(parts.state.name)
                TileFlame(parts)
            }
            when (parts.state.kind) {
                HabitKind.CHECK -> TileTick(parts = parts, modifier = Modifier.padding(start = 4.dp))

                HabitKind.AVOID -> TileAvoid(
                    parts = parts,
                    iconsOnly = true,
                    modifier = Modifier.padding(start = 8.dp).width(104.dp),
                )

                HabitKind.PERCENT -> PercentText(
                    value = parts.percent,
                    color = parts.color,
                    isDragging = parts.isDragging,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
        if (parts.state.kind == HabitKind.PERCENT) TilePercent(parts)
    }
}

@Composable
private fun CompactTile(parts: TileParts) {
    Column(modifier = Modifier.semantics(mergeDescendants = true) {}) {
        CompactTop(parts)
        when (parts.state.kind) {
            HabitKind.CHECK -> Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) { ScaleDown { TileFlame(parts) } }
                TileTick(parts)
            }

            HabitKind.AVOID -> {
                TileFlame(parts = parts, modifier = Modifier.padding(vertical = 10.dp))
                TileAvoid(parts = parts, iconsOnly = false)
            }

            HabitKind.PERCENT -> {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    ScaleDown(modifier = Modifier.weight(weight = 1f, fill = false)) { TileFlame(parts) }
                    ScaleDown(modifier = Modifier.weight(weight = 1f, fill = false).padding(start = 6.dp)) {
                        PercentText(value = parts.percent, color = parts.color, isDragging = parts.isDragging)
                    }
                }
                TilePercent(parts)
            }
        }
    }
}

/** The icon with the name beside it, or above it on the narrowest phones. */
@Composable
private fun CompactTop(parts: TileParts) {
    val screen = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    val narrow = screen < NARROW_SCREEN
    if (screen < NARROWEST_SCREEN) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TileIcon(parts = parts, box = SMALL_ICON_BOX)
            TileName(parts.state.name)
        }
        return
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (narrow) 8.dp else 10.dp),
    ) {
        TileIcon(parts = parts, box = if (narrow) SMALL_ICON_BOX else ICON_BOX)
        TileName(name = parts.state.name, modifier = Modifier.weight(1f))
    }
}

private const val ICON_SHADE_DARK = 0.22f
private const val ICON_SHADE_LIGHT = 0.16f

private fun iconShade(isDark: Boolean): Float = if (isDark) ICON_SHADE_DARK else ICON_SHADE_LIGHT

/** A 14 dp corner on a 44 dp box. */
private const val ICON_ROUNDING = 14f / 44f

@Composable
private fun TileIcon(parts: TileParts, box: Dp) {
    val colors = HpTheme.colors
    val state = parts.state
    val spoken = stringResource(R.string.ui_tile_open_cd, state.name)
    val open = parts.actions.onOpen
    val press = when {
        open == null -> Modifier

        parts.mode == TileMode.LIVE || parts.mode == TileMode.PREVIEW ->
            Modifier
                .semantics { contentDescription = spoken }
                .hpPress(onClick = { open(state.id) }, pressedScale = ICON_PRESSED)

        else -> Modifier.size(48.dp)
    }
    val shade = if (parts.slipped) colors.tint else parts.color.copy(alpha = iconShade(colors.isDark))
    Box(modifier = press, contentAlignment = Alignment.Center) {
        val tint = if (parts.slipped) colors.muted else parts.color
        Box(
            modifier = Modifier
                .size(box)
                .drawBehind { drawRoundRect(color = shade, cornerRadius = CornerRadius(size.width * ICON_ROUNDING)) },
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(
                icon = resolveHabitIcon(icon = state.icon, kind = state.kind, color = state.color),
                size = if (box >= ICON_BOX) 24.dp else 22.dp,
                active = parts.isActive && !parts.slipped,
                tint = tint,
                fillColor = parts.color.copy(alpha = ICON_FILL),
                accent = parts.color,
            )
        }
    }
}

@Composable
private fun TileName(name: String, modifier: Modifier = Modifier) {
    BasicText(
        text = name,
        modifier = modifier,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        style = HpType.body(
            sizeSp = 16f,
            weight = FontWeight.Medium,
            color = HpTheme.colors.ink,
            lineHeightMultiple = NAME_LINE,
        ).forName(name),
    )
}

@Composable
private fun TileFlame(parts: TileParts, modifier: Modifier = Modifier) {
    // Any progress above 0% lights the flame at once, also while the finger is still on the bar.
    val streak = if (parts.isDragging || parts.isSaving) parts.state.streakAt(parts.percent) else parts.state.streak
    HpStreak(
        count = streak.count,
        lit = streak.lit,
        modifier = modifier,
        onTintedLight = !HpTheme.colors.isDark && parts.isActive,
    )
}

@Composable
private fun TileTick(parts: TileParts, modifier: Modifier = Modifier) {
    val state = parts.state
    HpTickCircle(
        done = state.complete,
        onToggle = { parts.actions.onTick(state.id) },
        modifier = modifier.then(parts.tick.modifier),
        activeColor = parts.color,
        contentDescription = parts.tick.spoken ?: state.name,
        enabled = parts.mode == TileMode.LIVE,
        dimmed = parts.mode == TileMode.PREVIEW,
        pressedScale = parts.tick.pressedScale,
        isHeld = parts.tick.isHeld,
    )
}

@Composable
private fun TileAvoid(parts: TileParts, iconsOnly: Boolean, modifier: Modifier = Modifier) {
    val state = parts.state
    AvoidToggle(
        habitName = state.name,
        habitColor = parts.color,
        value = state.value,
        locked = parts.locked,
        iconsOnly = iconsOnly,
        onPick = { parts.actions.onSetValue(state.id, it) },
        modifier = modifier,
    )
}

@Composable
private fun TilePercent(parts: TileParts) {
    val state = parts.state
    PercentBar(
        habitName = state.name,
        value = parts.percent,
        color = parts.color,
        locked = parts.locked,
        onDrag = parts.onDrag,
        onCommit = parts.onLetGo,
    )
}
