package com.habitspen.core.designsystem.controls

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private const val RING_DURATION_MS = 700
private const val TICK_ON_MS = 520
private const val TICK_OFF_MS = 220
private const val ROLL_DURATION_MS = 380
private const val COUNT_UP_MS = 520
private const val START_ANGLE = -90f
private const val FULL_SWEEP = 360f
private const val MAX_SCORE = 100
private const val TICK_CHECK_RATIO = 0.52f

/**
 * Daily score progress ring (`HpScoreRing` in `hp_controls.dart`, stage-b.md §5):
 * 56 dp diameter, 5 dp stroke, 700 ms sweep animation, displays rounded score without `%`, and
 * announces `"Daily score <n> percent"` to TalkBack.
 */
@Composable
public fun HpScoreRing(
    scorePercent: Int?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    strokeWidth: Dp = 5.dp,
    accentColor: Color = HpTheme.colors.accent,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val clamped = scorePercent?.coerceIn(minimumValue = 0, maximumValue = MAX_SCORE)
    val sweepFraction = animateFloatAsState(
        targetValue = (clamped ?: 0) / MAX_SCORE.toFloat(),
        animationSpec = motion.slide(durationMs = RING_DURATION_MS),
        label = "HpScoreRingSweep",
    )
    val cd = if (clamped != null) {
        pluralStringResource(id = R.plurals.ds_score_ring_cd, count = clamped, clamped)
    } else {
        null
    }
    val textValue = clamped?.toString() ?: "—"
    Box(
        modifier = modifier
            .then(
                if (cd != null) {
                    Modifier.clearAndSetSemantics { contentDescription = cd }
                } else {
                    Modifier
                },
            )
            .size(size)
            .drawBehind {
                val strokePx = strokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(width = this.size.width - strokePx, height = this.size.height - strokePx)
                val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
                drawArc(
                    color = colors.line,
                    startAngle = START_ANGLE,
                    sweepAngle = FULL_SWEEP,
                    useCenter = false,
                    topLeft = Offset(x = inset, y = inset),
                    size = arcSize,
                    style = stroke,
                )
                val sweep = sweepFraction.value * FULL_SWEEP
                if (sweep > 0.5f) {
                    drawArc(
                        color = accentColor,
                        startAngle = START_ANGLE,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(x = inset, y = inset),
                        size = arcSize,
                        style = stroke,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = textValue,
            style = HpType.numeric(sizeSp = 17f).copy(color = colors.ink),
        )
    }
}

/**
 * Habit completion tick circle (`HpTickCircle` in `hp_controls.dart`, stage-b.md §5):
 * 40 dp (row/wide tile) or 32 dp (compact tile), 520 ms check-on spring / 220 ms off, reports
 * `"done"` / `"not done"` as TalkBack state.
 */
@Composable
public fun HpTickCircle(
    done: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 40.dp,
    activeColor: Color = HpTheme.colors.accent,
    checkColor: Color = HpColors.PureWhite,
    contentDescription: String? = null,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val stateLabel = stringResource(if (done) R.string.ds_tick_done else R.string.ds_tick_not_done)
    val progress = animateFloatAsState(
        targetValue = if (done) 1f else 0f,
        animationSpec = if (done) {
            motion.motionTween(durationMs = TICK_ON_MS, easing = HpEasing.SpringTick)
        } else {
            motion.motionTween(durationMs = TICK_OFF_MS, easing = HpEasing.EaseOut)
        },
        label = "HpTickProgress",
    )
    Box(
        modifier = modifier
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                this.stateDescription = stateLabel
                this.toggleableState = if (done) ToggleableState.On else ToggleableState.Off
                this.role = Role.Checkbox
            }
            .hpPress(
                onClick = onToggle,
                haptic = if (done) HapticTick.LIGHT else HapticTick.MEDIUM,
                role = Role.Checkbox,
            ),
        contentAlignment = Alignment.Center,
    ) {
        TickCircleFace(
            diameter = diameter,
            done = done,
            activeColor = activeColor,
            borderColor = colors.lineStrong,
            checkColor = checkColor,
            progressProvider = { progress.value },
        )
    }
}

@Composable
private fun TickCircleFace(
    diameter: Dp,
    done: Boolean,
    activeColor: Color,
    borderColor: Color,
    checkColor: Color,
    progressProvider: () -> Float,
) {
    Box(
        modifier = Modifier
            .size(diameter)
            .graphicsLayer {
                val p = progressProvider()
                val bump = if (done && p in 0.01f..0.99f) 1f + 0.08f * (1f - kotlin.math.abs(p - 0.5f) * 2f) else 1f
                scaleX = bump
                scaleY = bump
            }
            .background(
                color = if (done) activeColor else Color.Transparent,
                shape = CircleShape,
            )
            .border(
                width = 2.dp,
                color = if (done) activeColor else borderColor,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            HpIcon(
                icon = HpUiIcons.CHECK,
                size = diameter * TICK_CHECK_RATIO,
                active = true,
                tint = checkColor,
                accent = checkColor,
                strokeWidth = 2.4f,
                drawProgressProvider = { progressProvider().coerceIn(minimumValue = 0f, maximumValue = 1f) },
            )
        }
    }
}

/**
 * Per-digit rolling counter (`HpRollingNumber` in `hp_controls.dart`, stage-b.md §5):
 * rolls each changed digit in 380 ms with `HpEasing.Spring` under Full motion, fades in 120 ms
 * under Reduce motion, and snaps under Remove animations.
 */
@Composable
public fun HpRollingNumber(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = HpType.numeric(sizeSp = 16f),
    color: Color = HpTheme.colors.ink,
    prefix: String = "",
    suffix: String = "",
) {
    val motion = HpTheme.motion
    val formatted = value.toString()
    val resolvedStyle = style.copy(color = color)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (prefix.isNotEmpty()) BasicText(text = prefix, style = resolvedStyle)
        formatted.forEachIndexed { idx, ch ->
            RollingDigit(
                keyIndex = idx,
                digit = ch,
                style = resolvedStyle,
                isFullMotion = motion.isFull,
                rollSpecMs = ROLL_DURATION_MS,
            )
        }
        if (suffix.isNotEmpty()) BasicText(text = suffix, style = resolvedStyle)
    }
}

@Composable
private fun RollingDigit(keyIndex: Int, digit: Char, style: TextStyle, isFullMotion: Boolean, rollSpecMs: Int) {
    val motion = HpTheme.motion
    AnimatedContent(
        targetState = digit,
        transitionSpec = {
            if (isFullMotion) {
                val enter = slideInVertically(
                    animationSpec = motion.spring(durationMs = rollSpecMs),
                    initialOffsetY = { it / 2 },
                ) + fadeIn(animationSpec = motion.fade(durationMs = rollSpecMs / 2))
                val exit = slideOutVertically(
                    animationSpec = motion.motionTween(durationMs = rollSpecMs / 2),
                    targetOffsetY = { -it / 2 },
                ) + fadeOut(animationSpec = motion.fade(durationMs = rollSpecMs / 2))
                enter.togetherWith(exit)
            } else {
                fadeIn(animationSpec = motion.fade()).togetherWith(fadeOut(animationSpec = motion.fade()))
            }
        },
        label = "HpRollingDigit_$keyIndex",
    ) { ch ->
        BasicText(text = ch.toString(), style = style)
    }
}

/**
 * Smooth integer count-up (`HpCountUp` in `hp_controls.dart`, stage-b.md §5):
 * counts up to [value] in 520 ms under Full motion, and shows the final value at once under
 * Reduce motion or Remove animations.
 */
@Composable
public fun HpCountUp(
    value: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = HpType.numeric(sizeSp = 24f),
    color: Color = HpTheme.colors.ink,
    suffix: String = "",
) {
    val motion = HpTheme.motion
    val animated by animateIntAsState(
        targetValue = value,
        animationSpec = motion.motionTween(durationMs = COUNT_UP_MS, easing = HpEasing.EaseOut),
        label = "HpCountUp",
    )
    val formattedText = if (suffix.isEmpty()) animated.toString() else animated.toString() + suffix
    BasicText(
        text = formattedText,
        modifier = modifier,
        style = style.copy(color = color, letterSpacing = (-0.3f).sp),
    )
}
