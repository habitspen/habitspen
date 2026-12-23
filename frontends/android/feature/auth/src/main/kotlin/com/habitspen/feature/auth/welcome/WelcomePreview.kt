package com.habitspen.feature.auth.welcome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.EaseInCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpScoreRing
import com.habitspen.core.designsystem.icons.HpCrownIcon
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpPreviewCard
import com.habitspen.core.designsystem.theme.hpPreviewDepth
import com.habitspen.core.designsystem.theme.hpPreviewPill
import com.habitspen.core.domain.scoring.tileStreak
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.MONTH_SHORT
import com.habitspen.core.model.weekdayIndex
import com.habitspen.core.ui.ScaleDown
import com.habitspen.core.ui.tile.HabitTile
import com.habitspen.core.ui.tile.HabitTileActions
import com.habitspen.core.ui.tile.HabitTileState
import com.habitspen.core.ui.tile.TileTickLook
import com.habitspen.core.ui.week.WeekDayState
import com.habitspen.core.ui.week.WeekStrip
import com.habitspen.feature.auth.R
import kotlinx.coroutines.delay
import java.time.LocalDate
import kotlin.math.roundToInt

private const val LARGEST_TEXT = 1.25f
private const val DAYS_IN_WEEK = 7
private const val FULL = 100
private const val BY_HAND_RING_MS = 700
private const val DEMO_RING_MS = 900

/** From the last tick to **Perfect day**: when the ring reaches 100. */
private const val BY_HAND_WAIT_MS = 680L
private const val DEMO_WAIT_MS = 870L
private const val PILL_IN_MS = 520
private const val PILL_OUT_MS = 250
private const val PILL_FADE = 1.4f
private const val PILL_FROM = 0.78f
private const val PULSE_MS = 680
private const val TICK_PRESSED = 0.90f
private val TILE_RADIUS = 22.dp

private fun spec(habit: DemoHabit): Pair<ColorKey, IconKey> = when (habit) {
    DemoHabit.WATER -> ColorKey.AQUA to IconKey("water")
    DemoHabit.READ -> ColorKey.BLUE to IconKey("book")
}

private fun nameOf(habit: DemoHabit): Int = when (habit) {
    DemoHabit.WATER -> R.string.auth_preview_water
    DemoHabit.READ -> R.string.auth_preview_read
}

/** The week around [WelcomeUiState.today], with only today's score in it. */
internal fun previewWeek(state: WelcomeUiState, celebrates: Boolean): List<WeekDayState> {
    val today = state.today
    val monday = today.minusDays(today.weekdayIndex.toLong())
    return (0 until DAYS_IN_WEEK).map {
        val day: LocalDate = monday.plusDays(it.toLong())
        WeekDayState(
            day = day,
            isFuture = day.isAfter(today),
            isToday = day == today,
            score = if (day == today) (state.totals.score ?: 0.0).roundToInt() else 0,
            perfect = day == today && celebrates,
        )
    }
}

/**
 * A small Today that works (`welcome_preview.dart`), made of Today's own parts: the month, the score
 * ring, the week and two Tiles. Its text grows to 125% at most; Welcome scales it down as a whole.
 */
@Composable
internal fun WelcomePreview(state: WelcomeUiState, onEvent: (WelcomeEvent) -> Unit, sizes: WelcomeSizes) {
    val density = LocalDensity.current
    val limited = Density(density = density.density, fontScale = density.fontScale.coerceAtMost(LARGEST_TEXT))
    val demo = rememberWelcomeDemo(state = state, onEvent = onEvent)
    val celebrates = rememberCelebrates(state)
    CompositionLocalProvider(LocalDensity provides limited) {
        Box(modifier = Modifier.fillMaxWidth().then(demo.stageModifier)) {
            PreviewStack(sizes = sizes) {
                PreviewHeader(state = state, celebrates = celebrates, sizes = sizes)
                Spacer(modifier = Modifier.height(sizes.pick(roomy = 12.dp, compact = 8.dp)))
                WeekStrip(
                    days = previewWeek(state = state, celebrates = celebrates),
                    selectedIndex = state.today.weekdayIndex,
                )
                Spacer(modifier = Modifier.height(sizes.pick(roomy = 14.dp, compact = 10.dp)))
                PreviewTiles(state = state, demo = demo, onEvent = onEvent)
            }
            PerfectPill(visible = celebrates, modifier = Modifier.align(Alignment.TopCenter))
            if (demo.isPlaying) demo.Finger()
        }
    }
}

/** True once the ring has run to 100: the crown, the pill and the pulse come together then. */
@Composable
private fun rememberCelebrates(state: WelcomeUiState): Boolean {
    val motion = HpTheme.motion
    val isPerfect = state.totals.isPerfect
    var reached by remember { mutableStateOf(false) }
    LaunchedEffect(isPerfect) {
        reached = false
        if (!isPerfect) return@LaunchedEffect
        delay(if (state.isTakenOver) BY_HAND_WAIT_MS else DEMO_WAIT_MS)
        reached = true
    }
    return isPerfect && (reached || !motion.isFull)
}

/** The card with two more behind it that peek out below. */
@Composable
private fun PreviewStack(sizes: WelcomeSizes, content: @Composable () -> Unit) {
    val colors = HpTheme.colors
    val peek = sizes.pick(roomy = 10.dp, compact = 7.dp)
    val step = sizes.pick(roomy = 12.dp, compact = 9.dp)
    val inside = if (sizes.isCompact) {
        PaddingValues(start = 17.dp, top = 17.dp, end = 17.dp, bottom = 15.dp)
    } else {
        PaddingValues(start = 19.dp, top = 23.dp, end = 19.dp, bottom = 19.dp)
    }
    // Room above for the pill, which stands on the card's upper edge.
    Box(modifier = Modifier.padding(top = sizes.pick(roomy = 18.dp, compact = 14.dp))) {
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .padding(start = 28.dp, top = step * 2, end = 28.dp)
                .hpPreviewDepth(colors = colors, strength = 0.50f, cornerRadius = 26.dp),
        )
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .padding(start = 14.dp, top = step, end = 14.dp, bottom = peek)
                .hpPreviewDepth(colors = colors, strength = 0.80f, cornerRadius = 28.dp, isRaised = true),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = peek * 2)
                .hpPreviewCard(colors)
                .padding(inside),
        ) {
            content()
        }
    }
}

@Composable
private fun PreviewHeader(state: WelcomeUiState, celebrates: Boolean, sizes: WelcomeSizes) {
    val score = state.totals.score ?: 0.0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            BasicText(
                text = stringResource(R.string.auth_preview_today),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.Medium,
                    color = HpTheme.colors.muted,
                    lineHeightMultiple = 1.15f,
                ),
            )
            ScaleDown {
                HpPageTitle(
                    title = MONTH_SHORT[state.today.monthValue - 1],
                    fontSizeSp = if (sizes.isCompact) 30f else 34f,
                    letterSpacingSp = -0.7f,
                    maxLines = 1,
                )
            }
        }
        HpScoreRing(
            score = score,
            spoken = stringResource(R.string.auth_preview_score, score.roundToInt()),
            modifier = Modifier.pulse(color = HpTheme.colors.accent, clock = rememberPulse(celebrates)),
            size = sizes.pick(roomy = 60.dp, compact = 54.dp),
            durationMs = if (state.isTakenOver) BY_HAND_RING_MS else DEMO_RING_MS,
        )
    }
}

/** Runs from 0 to 1 each time the score reaches 100. */
@Composable
private fun rememberPulse(celebrates: Boolean): Animatable<Float, AnimationVector1D> {
    val motion = HpTheme.motion
    val clock = remember { Animatable(1f) }
    LaunchedEffect(celebrates) {
        if (!celebrates || !motion.isFull) return@LaunchedEffect
        clock.snapTo(0f)
        clock.animateTo(targetValue = 1f, animationSpec = motion.motionTween(PULSE_MS, easing = LinearEasing))
    }
    return clock
}

/** One ring that runs outwards from the score ring. */
private fun Modifier.pulse(color: Color, clock: Animatable<Float, AnimationVector1D>): Modifier = drawBehind {
    if (clock.value >= 1f) return@drawBehind
    val t = HpEasing.EaseOutCubic.transform(clock.value)
    drawCircle(
        color = color,
        radius = size.minDimension / 2f + 18.dp.toPx() * t,
        alpha = 0.65f * (1f - t),
        style = Stroke(width = (2.6f - 1.4f * t).dp.toPx()),
    )
}

@Composable
private fun PreviewTiles(state: WelcomeUiState, demo: WelcomeDemo, onEvent: (WelcomeEvent) -> Unit) {
    val haptics = HpTheme.haptics
    val actions = remember(haptics) {
        HabitTileActions(
            onTick = { id ->
                haptics.light()
                onEvent(WelcomeEvent.TickDemo(DemoHabit.valueOf(id.value)))
            },
        )
    }
    Row(
        modifier = Modifier.height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (habit in DemoHabit.entries) {
            PreviewTile(
                habit = habit,
                done = state.isDone(habit),
                demo = demo.takeIf { habit == DemoHabit.READ },
                actions = actions,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

/** One of the two Tiles. The one the demonstration ticks is clipped, for the ripple under its circle. */
@Composable
private fun PreviewTile(
    habit: DemoHabit,
    done: Boolean,
    demo: WelcomeDemo?,
    actions: HabitTileActions,
    modifier: Modifier,
) {
    val name = stringResource(nameOf(habit))
    val (color, icon) = spec(habit)
    val value = FULL.takeIf { done }
    val ripple = HabitColors.forHabit(color = color, isDark = HpTheme.colors.isDark).color
    val target = remember(demo, ripple) { demo?.run { Modifier.demoTarget(ripple) } ?: Modifier }
    HabitTile(
        state = HabitTileState(
            id = HabitId(habit.name),
            name = name,
            kind = HabitKind.CHECK,
            color = color,
            icon = icon,
            wide = false,
            value = value,
            streak = tileStreak(kind = HabitKind.CHECK, streakBefore = 0, value = value),
            streakBefore = 0,
        ),
        actions = actions,
        modifier = if (demo == null) modifier else modifier.clip(RoundedCornerShape(TILE_RADIUS)),
        tick = TileTickLook(
            modifier = target,
            spoken = stringResource(R.string.auth_preview_tick, name),
            pressedScale = TICK_PRESSED,
            isHeld = demo?.isPressing == true,
        ),
    )
}

/** **Perfect day** with the crown, on the card's upper edge. It pops in and slips away. */
@Composable
private fun PerfectPill(visible: Boolean, modifier: Modifier) {
    val motion = HpTheme.motion
    val colors = HpTheme.colors
    val clock = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        clock.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = motion.motionTween(if (visible) PILL_IN_MS else PILL_OUT_MS, easing = LinearEasing),
        )
    }
    val isShown by remember { derivedStateOf { clock.value > 0f } }
    if (!isShown && !visible) return
    Row(
        modifier = modifier
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
            .graphicsLayer {
                val v = clock.value
                val eased = if (visible) HpEasing.SpringSoft.transform(v) else EaseInCubic.transform(v)
                val scale = pillScale(eased)
                alpha = (v * PILL_FADE).coerceAtMost(1f)
                translationY = 10.dp.toPx() * (1f - eased)
                scaleX = scale
                scaleY = scale
            }
            .hpPreviewPill(colors)
            .defaultMinSize(minHeight = 36.dp)
            .padding(horizontal = 15.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        HpCrownIcon(size = PILL_CROWN)
        BasicText(
            text = stringResource(R.string.auth_preview_perfect),
            maxLines = 1,
            style = HpType.body(
                sizeSp = 14f,
                weight = FontWeight.Bold,
                color = colors.ink,
                lineHeightMultiple = 1.1f,
            ),
        )
    }
}

private val PILL_CROWN: Dp = 16.dp

private fun pillScale(eased: Float): Float = PILL_FROM + (1f - PILL_FROM) * eased
