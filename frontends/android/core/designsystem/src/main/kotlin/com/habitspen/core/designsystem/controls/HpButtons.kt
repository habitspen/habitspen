package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpSurface

private const val DEFAULT_PRESSED_SCALE = 0.96f
private const val DEFAULT_PRESS_MS = 150
private const val DISABLED_ALPHA = 0.35f
private val MIN_TAP_SIZE: Dp = 48.dp

/**
 * Press feedback modifier matching `HpPress` in `hp_controls.dart` (stage-b.md §5):
 * shrinks to [pressedScale] in [durationMs], enforces at least [minTapSize] (48 dp) hit area,
 * announces [role] (`Role.Button`), and fires [haptic] on click.
 */
public fun Modifier.hpPress(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = DEFAULT_PRESSED_SCALE,
    durationMs: Int = DEFAULT_PRESS_MS,
    haptic: HapticTick? = HapticTick.LIGHT,
    minTapSize: Dp = MIN_TAP_SIZE,
    role: Role = Role.Button,
    onClickLabel: String? = null,
): Modifier = composed {
    val motion = HpTheme.motion
    val haptics = HpTheme.haptics
    var pressed by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (pressed && enabled && motion.isFull) pressedScale else 1f,
        animationSpec = motion.motionTween(durationMs = durationMs),
        label = "HpPressScale",
    )
    val interactionSource = remember { MutableInteractionSource() }
    this
        .defaultMinSize(minWidth = minTapSize, minHeight = minTapSize)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .pointerInput(enabled) {
            if (!enabled) return@pointerInput
            awaitPointerEventScope {
                while (true) {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClickLabel = onClickLabel,
            role = role,
            onClick = {
                if (haptic != null) haptics.tick(haptic)
                onClick()
            },
        )
}

/** `HpSurfaceButton` and `HpRaisedButton`: drawn 40 dp tall inside a 48 dp press area. */
private val COMPACT_PILL = 44.dp
private val SMALL_PILL_HEIGHT = 40.dp
private val SMALL_PILL_PADDING = PaddingValues(start = 10.dp, top = 6.dp, end = 14.dp, bottom = 6.dp)

/**
 * Surface control button (`HpSurfaceButton` in `hp_controls.dart`). Grows with large text and
 * renders at 35% opacity when disabled.
 */
@Composable
public fun HpSurfaceButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = HpRadii.FULL,
    contentPadding: PaddingValues = SMALL_PILL_PADDING,
    haptic: HapticTick? = HapticTick.LIGHT,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .hpPress(onClick = onClick, enabled = enabled, haptic = haptic)
            .wrapContentHeight()
            .hpSurface(colors = colors, cornerRadius = cornerRadius)
            .defaultMinSize(minHeight = SMALL_PILL_HEIGHT)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = HpSpace.S, alignment = Alignment.CenterHorizontally),
        content = content,
    )
}

/**
 * Raised button (`HpRaisedButton` in `hp_controls.dart`). Grows with large text and renders at
 * 35% opacity when disabled.
 */
@Composable
public fun HpRaisedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = HpRadii.FULL,
    contentPadding: PaddingValues = SMALL_PILL_PADDING,
    haptic: HapticTick? = HapticTick.LIGHT,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .hpPress(onClick = onClick, enabled = enabled, haptic = haptic)
            .wrapContentHeight()
            .hpRaised(colors = colors, cornerRadius = cornerRadius)
            .defaultMinSize(minHeight = SMALL_PILL_HEIGHT)
            .padding(contentPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = HpSpace.S, alignment = Alignment.CenterHorizontally),
        content = content,
    )
}

/**
 * Primary, secondary, or destructive pill button (`HpPillButton` in `hp_controls.dart`).
 * Grows cleanly with 2× system font scale and renders at 35% opacity when disabled.
 */
@Composable
public fun HpPillButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    destructive: Boolean = false,
    enabled: Boolean = true,
    leadingIcon: HpIconName? = null,
    trailingIcon: HpIconName? = null,
    haptic: HapticTick? = HapticTick.LIGHT,
    reversed: Boolean = false,
    compact: Boolean = false,
) {
    val colors = HpTheme.colors
    val foreground = when {
        destructive -> HpColors.PureWhite
        reversed -> colors.reverseInk
        primary -> colors.callToActionForeground
        else -> colors.ink
    }
    val shape = RoundedCornerShape(HpRadii.FULL)
    val bgModifier = when {
        destructive -> Modifier.background(color = colors.destructive, shape = shape)
        reversed -> Modifier.background(color = colors.reverse, shape = shape)
        primary -> Modifier.background(color = colors.callToActionBackground, shape = shape)
        else -> Modifier.hpSurface(colors = colors, cornerRadius = HpRadii.FULL)
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .hpPress(onClick = onClick, enabled = enabled, haptic = haptic)
            // Compact draws 44 dp and keeps the 48 dp touch target.
            .then(if (compact) Modifier.wrapContentHeight().defaultMinSize(minHeight = COMPACT_PILL) else Modifier)
            .then(bgModifier)
            .padding(horizontal = 20.dp, vertical = if (compact) 10.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(space = HpSpace.S, alignment = Alignment.CenterHorizontally),
    ) {
        if (leadingIcon != null) {
            HpIcon(icon = leadingIcon, size = 18.dp, tint = foreground, accent = foreground)
        }
        BasicText(
            text = label,
            style = HpType.label().copy(color = foreground),
        )
        if (trailingIcon != null) {
            HpIcon(icon = trailingIcon, size = 18.dp, tint = foreground, accent = foreground)
        }
    }
}

/**
 * Circular icon button (`HpCircleButton` in `hp_controls.dart`) with a guaranteed 48 dp touch
 * target regardless of visual [diameter].
 */
@Composable
public fun HpCircleButton(
    icon: HpIconName,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 40.dp,
    iconSize: Dp = 18.dp,
    enabled: Boolean = true,
    raised: Boolean = false,
    active: Boolean = false,
    tint: Color? = null,
    haptic: HapticTick? = HapticTick.LIGHT,
) {
    val colors = HpTheme.colors
    val resolvedTint = tint ?: if (active) colors.accentText else colors.ink
    val circleSurface = if (raised) {
        Modifier.hpRaised(colors = colors, cornerRadius = diameter / 2)
    } else {
        Modifier.hpSurface(colors = colors, cornerRadius = diameter / 2)
    }
    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .semantics {
                this.contentDescription = contentDescription
                this.role = Role.Button
            }
            .hpPress(onClick = onClick, enabled = enabled, haptic = haptic),
        contentAlignment = Alignment.Center,
    ) {
        CircleButtonFace(
            diameter = diameter,
            modifier = circleSurface,
        ) {
            HpIcon(
                icon = icon,
                size = iconSize,
                active = active,
                tint = resolvedTint,
                accent = colors.accent,
            )
        }
    }
}

@Composable
private fun CircleButtonFace(diameter: Dp, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .requiredSize(diameter)
            .then(modifier)
            .background(color = Color.Transparent, shape = CircleShape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}
