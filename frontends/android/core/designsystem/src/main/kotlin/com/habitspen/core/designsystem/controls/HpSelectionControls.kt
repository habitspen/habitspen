package com.habitspen.core.designsystem.controls

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpShadow
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.model.Importance

private const val SWITCH_ANIM_MS = 300
private const val SWITCH_FADE_MS = 250
private const val SEGMENT_ANIM_MS = 240
private val SWITCH_TRACK_WIDTH: Dp = 50.dp
private val SWITCH_TRACK_HEIGHT: Dp = 30.dp
private val SWITCH_KNOB_SIZE: Dp = 24.dp
private val knobShadows = listOf(
    HpShadow(color = Color(0x4D000000), blur = 6.dp, spread = (-1).dp, offsetX = 0.dp, offsetY = 2.dp),
)
private val SWITCH_PADDING: Dp = 3.dp
private val SEGMENT_INSET: Dp = 4.dp
private val SEGMENT_GAP: Dp = 7.dp
private val SEGMENT_MIN_SP = 9.sp
private val WEIGHT_MIN_SP = 6.sp
private const val LARGE_LABEL_SP = 16.5f
private val SEGMENT_HEIGHT = 48.dp
private val SEGMENT_LARGE_HEIGHT = 52.dp
private const val SEGMENT_DISABLED_ALPHA = 0.55f

/**
 * Habits Pen toggle switch (`HpSwitch` in `hp_controls.dart`, stage-b.md §5).
 * Reads knob slide position inside `graphicsLayer` so frame ticks never recompose (S1).
 */
@Composable
public fun HpSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentDescription: String? = null,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val density = LocalDensity.current
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.accent else colors.line,
        animationSpec = motion.fade(durationMs = SWITCH_FADE_MS),
        label = "HpSwitchTrack",
    )
    val knobFraction = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = motion.motionTween(durationMs = SWITCH_ANIM_MS, easing = HpEasing.Spring),
        label = "HpSwitchKnob",
    )
    val travelPx = with(density) { (SWITCH_TRACK_WIDTH - SWITCH_KNOB_SIZE - SWITCH_PADDING * 2).toPx() }
    Box(
        modifier = modifier
            .size(width = 60.dp, height = 48.dp)
            .semantics {
                if (contentDescription != null) this.contentDescription = contentDescription
                this.role = Role.Switch
                this.toggleableState = if (checked) ToggleableState.On else ToggleableState.Off
            }
            .hpPress(
                onClick = { onCheckedChange(!checked) },
                enabled = enabled,
                role = Role.Switch,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = SWITCH_TRACK_WIDTH, height = SWITCH_TRACK_HEIGHT)
                .background(color = trackColor, shape = RoundedCornerShape(HpRadii.FULL))
                .padding(SWITCH_PADDING),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(SWITCH_KNOB_SIZE)
                    .graphicsLayer { translationX = travelPx * knobFraction.value }
                    .hpShadows(knobShadows, CircleShape)
                    .background(color = Color.White, shape = CircleShape),
            )
        }
    }
}

/**
 * Segmented pill selector (`HpSegmented` in `hp_controls.dart`, stage-b.md §5).
 *
 * When [position] is supplied (e.g. driven continuously by a horizontal swipe), the sliding knob
 * reads `position()` inside `graphicsLayer` with zero per-frame recomposition (S1). A control that
 * is not [enabled] keeps showing its choice and dims the others. [leading] draws before a label.
 */
@Composable
public fun HpSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    position: (() -> Float)? = null,
    enabled: Boolean = true,
    leading: (@Composable (index: Int, selected: Boolean) -> Unit)? = null,
    large: Boolean = false,
    descriptions: List<String>? = null,
) {
    if (options.isEmpty()) return
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val density = LocalDensity.current
    var innerWidthPx by remember { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(minimumValue = 0, maximumValue = options.lastIndex)
    val animatedIndex = animateFloatAsState(
        targetValue = clampedIndex.toFloat(),
        animationSpec = motion.slide(durationMs = SEGMENT_ANIM_MS),
        label = "HpSegmentedKnob",
    )
    val resolvedPosition: () -> Float = position ?: { animatedIndex.value }
    val count = options.size
    Box(
        modifier = modifier
            .fillMaxWidth()
            .segmentTrack(colors)
            .padding(SEGMENT_INSET)
            .onSizeChanged { innerWidthPx = it.width },
    ) {
        val segmentWidthDp = with(density) { (innerWidthPx.toFloat() / count).toDp() }
        if (innerWidthPx > 0) {
            Box(
                modifier = Modifier
                    .matchParentSize(),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .width(segmentWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val maxIdx = (count - 1).toFloat()
                            val p = resolvedPosition().coerceIn(minimumValue = 0f, maximumValue = maxIdx)
                            translationX = (innerWidthPx.toFloat() / count) * p
                        }
                        .hpRaised(colors = colors, cornerRadius = HpRadii.FULL),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { idx, label ->
                SegmentTab(
                    label = label,
                    selected = idx == clampedIndex,
                    enabled = enabled,
                    onClick = { onSelect(idx) },
                    modifier = Modifier.weight(1f),
                    leading = leading?.let { draw -> { draw(idx, idx == clampedIndex) } },
                    large = large,
                    description = descriptions?.getOrNull(idx),
                )
            }
        }
    }
}

/** The track is the card colour, outlined only under Liquid Glass (`HpSegmented`). */
private fun Modifier.segmentTrack(colors: HpColors): Modifier {
    val shape = RoundedCornerShape(HpRadii.FULL)
    val track = background(color = colors.card, shape = shape)
    return if (colors.isGlass) track.border(width = 1.dp, color = colors.hairBorder, shape = shape) else track
}

// Reason: private segment forwards its label, state and slot without a holder object.
@Suppress("LongParameterList")
@Composable
private fun SegmentTab(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    large: Boolean = false,
    description: String? = null,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier
            .alpha(if (enabled || selected) 1f else SEGMENT_DISABLED_ALPHA)
            .defaultMinSize(minHeight = if (large) SEGMENT_LARGE_HEIGHT else SEGMENT_HEIGHT)
            .semantics {
                this.selected = selected
                this.role = Role.Tab
                if (description != null) contentDescription = description
            }
            .hpPress(
                onClick = onClick,
                enabled = enabled,
                pressedScale = 0.98f,
                minTapSize = 44.dp,
                role = Role.Tab,
            )
            .padding(horizontal = HpSpace.XS, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SEGMENT_GAP, Alignment.CenterHorizontally),
    ) {
        leading?.invoke()
        val ink = if (selected) colors.onSurfaceStrong else colors.muted
        val style = if (large) {
            HpType.body(sizeSp = LARGE_LABEL_SP, weight = FontWeight.Bold, color = ink, letterSpacingSp = 0f)
        } else {
            HpType.body(weight = FontWeight.Bold, color = ink, letterSpacingSp = 0f)
        }
        // Large text shrinks to fit its segment rather than being cut off.
        BasicText(
            text = label,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = SEGMENT_MIN_SP, maxFontSize = style.fontSize),
            style = style,
        )
    }
}

/**
 * Three-bar importance display or picker (`HpWeightBars` in `hp_controls.dart`, stage-b.md §5).
 */
@Composable
public fun HpWeightBars(
    importance: Importance,
    modifier: Modifier = Modifier,
    onSelect: ((Importance) -> Unit)? = null,
    activeColor: Color = HpTheme.colors.accent,
) {
    val colors = HpTheme.colors
    val labelText = when (importance) {
        Importance.LOW -> stringResource(R.string.ds_weight_low)
        Importance.MEDIUM -> stringResource(R.string.ds_weight_medium)
        Importance.HIGH -> stringResource(R.string.ds_weight_high)
    }
    val cd = stringResource(R.string.ds_weight_cd, labelText)
    if (onSelect == null) {
        WeightBarsGlyph(
            level = importance.wire,
            activeColor = activeColor,
            inactiveColor = colors.lineStrong,
            modifier = modifier.semantics { contentDescription = cd },
        )
        return
    }
    // All three as tall as the tallest, also when one word had to shrink.
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        for (option in Importance.entries) {
            WeightOptionButton(
                option = option,
                selected = option == importance,
                activeColor = activeColor,
                onClick = { onSelect(option) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun WeightOptionButton(
    option: Importance,
    selected: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val text = when (option) {
        Importance.LOW -> stringResource(R.string.ds_weight_low)
        Importance.MEDIUM -> stringResource(R.string.ds_weight_medium)
        Importance.HIGH -> stringResource(R.string.ds_weight_high)
    }
    val surface = if (selected) {
        Modifier.hpRaised(colors = colors, cornerRadius = HpRadii.R14)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.R14)
    }
    Row(
        modifier = modifier
            .semantics { this.selected = selected }
            .hpPress(onClick = onClick)
            .then(surface)
            .padding(horizontal = HpSpace.S, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = 6.dp, alignment = Alignment.CenterHorizontally),
    ) {
        WeightBarsGlyph(
            level = option.wire,
            activeColor = if (selected) activeColor else colors.muted,
            inactiveColor = colors.lineStrong,
        )
        // Large text shrinks to fit its button rather than being cut off.
        val style = HpType.label().copy(color = if (selected) colors.ink else colors.muted)
        BasicText(
            text = text,
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = WEIGHT_MIN_SP, maxFontSize = style.fontSize),
            style = style,
        )
    }
}

@Composable
private fun WeightBarsGlyph(level: Int, activeColor: Color, inactiveColor: Color, modifier: Modifier = Modifier) {
    val heights = listOf(7.dp, 11.dp, 15.dp)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        heights.forEachIndexed { idx, barHeight ->
            val lit = idx < level
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(barHeight)
                    .background(
                        color = if (lit) activeColor else inactiveColor,
                        shape = RoundedCornerShape(2.dp),
                    ),
            )
        }
    }
}
