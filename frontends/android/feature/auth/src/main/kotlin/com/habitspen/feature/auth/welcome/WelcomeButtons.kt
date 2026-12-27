package com.habitspen.feature.auth.welcome

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.designsystem.theme.mixColors
import com.habitspen.core.model.ThemeId
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.auth.R

private const val DOWN_MS = 110
private const val UP_MS = 260
private const val START_SHRINKS = 0.03f
private const val LOG_IN_SHRINKS = 0.02f
private const val DISABLED_ALPHA = 0.45f
private const val LABEL_LINE = 1.15f

/** Up to this text size the label stands in the middle of the button, beside the arrow. */
private const val CENTRED_UP_TO = 1.25f
private val PILL = RoundedCornerShape(HpRadii.FULL)
private val FOCUS_ROOM = 4.dp
private val ARROW_CIRCLE = 40.dp

/** A press that goes down in 110 ms and springs back in 260 ms. */
@Stable
private class PressMove(private val motion: HpMotion) {
    private val clock = Animatable(0f)
    private var isDown: Boolean by mutableStateOf(false)

    /** How far it is pressed, evenly. */
    val even: Float get() = clock.value

    /** The same, eased; the way back overshoots. Nothing moves under Reduce motion. */
    val eased: Float
        get() = when {
            !motion.isFull -> 0f
            isDown -> EaseOut.transform(clock.value)
            else -> 1f - HpEasing.SpringSoft.transform(1f - clock.value)
        }

    suspend fun follow(down: Boolean) {
        val target = if (down) 1f else 0f
        if (clock.value == target) return
        isDown = down
        val ms = if (down) DOWN_MS * (1f - clock.value) else UP_MS * clock.value
        clock.animateTo(targetValue = target, animationSpec = motion.motionTween(ms.toInt(), easing = LinearEasing))
    }
}

/** The room a button keeps for its focus ring, and the press that both buttons share. */
@Composable
private fun PressablePill(
    spoken: String,
    enabled: Boolean,
    shrinks: Float,
    onClick: () -> Unit,
    content: @Composable BoxScope.(PressMove) -> Unit,
) {
    val motion = HpTheme.motion
    val accent = HpTheme.colors.accent
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val isFocused by touches.collectIsFocusedAsState()
    val press = remember(motion) { PressMove(motion) }
    LaunchedEffect(key1 = press, key2 = isPressed, key3 = enabled) { press.follow(down = isPressed && enabled) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = spoken }
            .clickable(
                interactionSource = touches,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .graphicsLayer {
                val scale = 1f - shrinks * press.eased
                scaleX = scale
                scaleY = scale
            }
            .then(if (isFocused) Modifier.border(width = 2.dp, color = accent, shape = PILL) else Modifier)
            .padding(FOCUS_ROOM),
        content = { content(press) },
    )
}

/** Black, with an orange arrow; while the app is being set up it says so and doesn't answer. */
@Composable
internal fun StartButton(isStarting: Boolean, minHeight: Dp, onClick: () -> Unit) {
    val spoken = stringResource(if (isStarting) R.string.auth_welcome_starting_cd else R.string.auth_welcome_guest)
    val isCentred = LocalDensity.current.fontScale <= CENTRED_UP_TO && !isStarting
    PressablePill(spoken = spoken, enabled = !isStarting, shrinks = START_SHRINKS, onClick = onClick) { press ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .startGround(colors = HpTheme.colors, press = press)
                .defaultMinSize(minHeight = minHeight)
                .padding(startPadding(isCentred = isCentred, isStarting = isStarting, isDark = HpTheme.colors.isDark)),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isStarting) SettingUp() else StartLabel(press)
        }
    }
}

private fun startPadding(isCentred: Boolean, isStarting: Boolean, isDark: Boolean): PaddingValues {
    // In the dark themes the border takes its own room.
    val edge = if (isDark) 1.dp else 0.dp
    return PaddingValues(
        start = edge + if (isCentred) 56.dp else 20.dp,
        top = edge + 8.dp,
        end = edge + if (isStarting) 20.dp else 8.dp,
        bottom = edge + 8.dp,
    )
}

private fun Modifier.startGround(colors: HpColors, press: PressMove): Modifier {
    val lighter = mixColors(
        start = colors.reverse,
        stop = HpColors.PureWhite,
        fraction = if (colors.isDark) 0.08f else 0.12f,
    )
    val edge = if (colors.isDark) Modifier.border(width = 1.dp, color = colors.raisedBorder, shape = PILL) else Modifier
    return this
        .startShadow(colors = colors, press = press)
        .pillFill { mixColors(start = colors.reverse, stop = lighter, fraction = press.even) }
        .then(edge)
        .hpTopHighlight(color = startHighlight(colors), cornerRadius = HpRadii.FULL)
}

@Composable
private fun RowScope.StartLabel(press: PressMove) {
    val colors = HpTheme.colors
    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
        ScaleDown {
            BasicText(
                text = stringResource(R.string.auth_welcome_guest),
                maxLines = 1,
                style = startLabelStyle(colors),
            )
        }
    }
    Box(
        modifier = Modifier
            .padding(start = 8.dp)
            .size(ARROW_CIRCLE)
            .background(color = colors.accent, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = HpUiIcons.ARROW,
            modifier = Modifier.graphicsLayer {
                translationX = 3.dp.toPx() * press.eased.coerceIn(minimumValue = 0f, maximumValue = 1.2f)
            },
            size = 19.dp,
            tint = colors.switchKnob,
            accent = colors.switchKnob,
            strokeWidth = 2.4f,
        )
    }
}

@Composable
private fun RowScope.SettingUp() {
    val colors = HpTheme.colors
    HpSpinner(size = 16.dp, strokeWidth = 2.2.dp, color = colors.reverseInk)
    BasicText(
        text = stringResource(R.string.auth_welcome_starting),
        modifier = Modifier.weight(weight = 1f, fill = false).padding(start = 10.dp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = startLabelStyle(colors),
    )
}

@Composable
@ReadOnlyComposable
private fun startLabelStyle(colors: HpColors) = HpType.display(
    sizeSp = 17f,
    weight = FontWeight.Medium,
    color = colors.reverseInk,
    lineHeightMultiple = LABEL_LINE,
)

private fun startHighlight(colors: HpColors): Color? = when {
    colors.isGlass -> colors.raisedTopHighlight
    colors.isDark -> HpColors.PureWhite.copy(alpha = 0.10f)
    else -> HpColors.PureWhite.copy(alpha = 0.16f)
}

private fun Modifier.pillFill(color: () -> Color): Modifier = drawBehind {
    drawRoundRect(color = color(), cornerRadius = CornerRadius(size.height / 2f))
}

/** One value of the black button's shadow: at rest, and fully pressed. */
private class Pressing(private val rest: Float, private val down: Float) {
    fun at(press: Float): Float = rest + (down - rest) * press
}

private val shadowBlur = Pressing(rest = 16f, down = 7f)
private val shadowSpread = Pressing(rest = -4f, down = -2f)
private val shadowDrop = Pressing(rest = 6f, down = 2f)
private val shadowInLight = Pressing(rest = 0.18f, down = 0.12f)
private val shadowInDark = Pressing(rest = 0.40f, down = 0.28f)

/** The soft shadow under the black button; it draws in while pressed. Black has none. */
private fun Modifier.startShadow(colors: HpColors, press: PressMove): Modifier {
    if (colors.id == ThemeId.BLACK) return this
    val strength = if (colors.isDark) shadowInDark else shadowInLight
    return dropShadow(shape = PILL) {
        val down = press.even
        radius = shadowBlur.at(down).dp.toPx()
        spread = shadowSpread.at(down).dp.toPx()
        offset = Offset(x = 0f, y = shadowDrop.at(down).dp.toPx())
        color = HpColors.PureBlack
        alpha = strength.at(down)
    }
}

/** White, or the card's colour in the dark themes, with a hairline around it. */
@Composable
internal fun LogInButton(enabled: Boolean, minHeight: Dp, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val resting = if (colors.isDark) colors.card else colors.raised
    val pressed = if (colors.isDark) colors.hover else colors.surface
    val label = stringResource(R.string.auth_welcome_account)
    PressablePill(spoken = label, enabled = enabled, shrinks = LOG_IN_SHRINKS, onClick = onClick) { press ->
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clearAndSetSemantics {}
                .graphicsLayer { alpha = if (enabled) 1f else DISABLED_ALPHA }
                .pillFill { mixColors(start = resting, stop = pressed, fraction = press.even) }
                .border(width = 1.dp, color = if (colors.isDark) colors.hairBorder else colors.line, shape = PILL)
                .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.FULL)
                .defaultMinSize(minHeight = minHeight)
                .padding(horizontal = 21.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            ScaleDown {
                BasicText(
                    text = label,
                    maxLines = 1,
                    style = HpType.body(
                        sizeSp = 16f,
                        weight = FontWeight.SemiBold,
                        color = colors.ink,
                        lineHeightMultiple = LABEL_LINE,
                    ),
                )
            }
        }
    }
}
