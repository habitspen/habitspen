package com.habitspen.core.designsystem.controls

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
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
import androidx.compose.runtime.ReadOnlyComposable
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
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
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
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpRaised
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.designsystem.theme.hpTopHighlight

private const val DEFAULT_PRESSED_SCALE = 0.96f
private const val DEFAULT_PRESS_MS = 150
private const val DISABLED_ALPHA = 0.35f
private const val CIRCLE_PRESSED_SCALE = 0.92f
private val MIN_TAP_SIZE: Dp = 48.dp

/**
 * Press feedback modifier matching `HpPress` in `hp_controls.dart` (stage-b.md §5):
 * shrinks to [pressedScale] in [durationMs], enforces at least [minTapSize] (48 dp) hit area,
 * announces [role] (`Role.Button`), and fires [haptic] on click, which buttons don't do by themselves.
 * While [isHeld] it looks pressed without a finger.
 */
public fun Modifier.hpPress(
    onClick: () -> Unit,
    enabled: Boolean = true,
    pressedScale: Float = DEFAULT_PRESSED_SCALE,
    durationMs: Int = DEFAULT_PRESS_MS,
    haptic: HapticTick? = null,
    minTapSize: Dp = MIN_TAP_SIZE,
    role: Role = Role.Button,
    onClickLabel: String? = null,
    isHeld: Boolean = false,
): Modifier = composed {
    val motion = HpTheme.motion
    val haptics = HpTheme.haptics
    var pressed by remember { mutableStateOf(false) }
    val shrinks = enabled && motion.isFull && (pressed || isHeld)
    val scaleState = animateFloatAsState(
        targetValue = if (shrinks) pressedScale else 1f,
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
            if (enabled) followFinger { pressed = it }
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

private suspend fun PointerInputScope.followFinger(onPressed: (Boolean) -> Unit) = awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    onPressed(true)
    waitForUpOrCancellation()
    onPressed(false)
}

/** `HpSurfaceButton` and `HpRaisedButton`: drawn 40 dp tall inside a 48 dp press area. */
private val COMPACT_PILL = 44.dp
private val SMALL_PILL_GAP = 7.dp
private val COMPACT_PADDING = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
private val PILL_PADDING = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
private val LOW_PILL_PADDING = PaddingValues(horizontal = 15.dp, vertical = 8.dp)
private val SMALL_PILL_HEIGHT = 40.dp

// Nothing above or below, as in today's app: the least height gives the room, so large text doesn't make it taller.
private val SMALL_PILL_PADDING = PaddingValues(start = 11.dp, end = 15.dp)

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
    haptic: HapticTick? = null,
    minHeight: Dp = SMALL_PILL_HEIGHT,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .hpPress(onClick = onClick, enabled = enabled, haptic = haptic)
            .wrapContentHeight()
            .hpSurface(colors = colors, cornerRadius = cornerRadius)
            .defaultMinSize(minHeight = minHeight)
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
    haptic: HapticTick? = null,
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
    haptic: HapticTick? = null,
    reversed: Boolean = false,
    compact: Boolean = false,
    minHeight: Dp? = null,
    contentPadding: PaddingValues? = null,
    spoken: String? = null,
) {
    val colors = HpTheme.colors
    // The full-width answers of a dialog are higher and written larger than the pills on a screen.
    val drawnHeight = minHeight ?: COMPACT_PILL.takeIf { compact } ?: SMALL_PILL_HEIGHT.takeIf { reversed }
    val isSmall = drawnHeight != null
    val ownPadding = when {
        compact -> COMPACT_PADDING
        isSmall -> LOW_PILL_PADDING
        else -> PILL_PADDING
    }
    val foreground = when {
        destructive -> HpColors.PureWhite
        reversed -> colors.reverseInk
        primary -> colors.callToActionForeground
        else -> if (isSmall) colors.onSurfaceStrong else colors.ink
    }
    Row(
        modifier = modifier
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .spokenAs(spoken)
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = CIRCLE_PRESSED_SCALE, haptic = haptic)
            .drawnAt(drawnHeight)
            .pillGround(colors = colors, primary = primary, destructive = destructive, reversed = reversed)
            .padding(contentPadding ?: ownPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(
            space = if (isSmall) SMALL_PILL_GAP else HpSpace.S,
            alignment = Alignment.CenterHorizontally,
        ),
    ) {
        PillIcon(icon = leadingIcon, tint = foreground)
        BasicText(
            text = label,
            // A name of its own replaces the label for TalkBack.
            modifier = if (spoken != null) Modifier.clearAndSetSemantics {} else Modifier,
            style = pillText(isSmall = isSmall, isFilled = primary || reversed, color = foreground),
        )
        PillIcon(icon = trailingIcon, tint = foreground)
    }
}

@Composable
private fun PillIcon(icon: HpIconName?, tint: Color) {
    if (icon != null) HpIcon(icon = icon, size = 18.dp, tint = tint, accent = tint)
}

/** Drawn lower than 48 dp, a pill keeps the 48 dp touch target. */
private fun Modifier.drawnAt(height: Dp?): Modifier =
    if (height == null) this else wrapContentHeight().defaultMinSize(minHeight = height)

@Composable
@ReadOnlyComposable
private fun pillText(isSmall: Boolean, isFilled: Boolean, color: Color): TextStyle = when {
    !isSmall -> HpType.label(color = color)

    else -> HpType.body(
        sizeSp = 14f,
        weight = if (isFilled) FontWeight.Bold else FontWeight.SemiBold,
        color = color,
        lineHeightMultiple = 1.15f,
    )
}

private fun Modifier.spokenAs(name: String?): Modifier =
    if (name == null) this else semantics { contentDescription = name }

private fun Modifier.pillGround(
    colors: HpColors,
    primary: Boolean,
    destructive: Boolean,
    reversed: Boolean,
): Modifier {
    val shape = RoundedCornerShape(HpRadii.FULL)
    return when {
        destructive -> background(color = colors.destructive, shape = shape)

        // On Liquid Glass a reversed pill has the raised edge and its light line on top.
        reversed && colors.isGlass ->
            background(color = colors.reverse, shape = shape)
                .border(width = 1.dp, color = colors.raisedBorder, shape = shape)
                .hpTopHighlight(color = colors.raisedTopHighlight, cornerRadius = HpRadii.FULL)
                .hpInsideEdge()

        reversed -> background(color = colors.reverse, shape = shape)

        primary -> background(color = colors.callToActionBackground, shape = shape)

        else -> hpSurface(colors = colors, cornerRadius = HpRadii.FULL).hpInsideEdge()
    }
}

/**
 * Circular icon button (`HpCircleButton` in `hp_controls.dart`) with a guaranteed 48 dp touch
 * target regardless of visual [diameter]. An arrow gives [nudge] when tapped, to the right or, below
 * zero, to the left; an icon that becomes [active] straightens up from a slight tilt.
 */
@Composable
public fun HpCircleButton(
    icon: HpIconName,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    diameter: Dp = 40.dp,
    iconSize: Dp = if (diameter >= 44.dp) 22.dp else 20.dp,
    enabled: Boolean = true,
    raised: Boolean = false,
    active: Boolean = false,
    tint: Color? = null,
    haptic: HapticTick? = null,
    nudge: Dp = 0.dp,
) {
    val colors = HpTheme.colors
    val moves = rememberCircleButtonMoves(active = active, nudge = nudge)
    val resolvedTint = tint ?: colors.onSurfaceStrong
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
            .hpPress(
                onClick = {
                    moves.nudge()
                    onClick()
                },
                enabled = enabled,
                pressedScale = CIRCLE_PRESSED_SCALE,
                haptic = haptic,
            ),
        contentAlignment = Alignment.Center,
    ) {
        CircleButtonFace(
            diameter = diameter,
            modifier = circleSurface,
        ) {
            HpIcon(
                icon = icon,
                modifier = Modifier.graphicsLayer(block = moves.layer),
                size = iconSize,
                active = active,
                tint = resolvedTint,
                fillColor = colors.navFill,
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
