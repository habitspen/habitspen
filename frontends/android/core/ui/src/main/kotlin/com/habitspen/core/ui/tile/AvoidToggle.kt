package com.habitspen.core.ui.tile

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.R

private const val CLEAN_VALUE = 100
private const val SLIP_VALUE = 0
private const val SLIDE_MS = 380
private const val POP_MS = 300
private const val COLOR_MS = 200
private const val HIDDEN = 0.001f
private const val POP_FROM = 0.72f
private const val LOCKED_ALPHA = 0.55f
private const val SLIP_FILL = 0.24f
private const val SLIP_EDGE = 0.55f
private const val HALF_PRESSED = 0.94f
private val TRACK_HEIGHT = 48.dp
private val KNOB_INSET = 4.dp

/** Wide enough for the words beside the icons: half of 150 dp. */
private val HALF_WITH_WORDS = 75.dp

private enum class AvoidChoice { NONE, CLEAN, SLIP }

/** What the knob looks like while it is drawn. */
private class Knob(val side: () -> Float, val shown: () -> Float, val fill: () -> Color, val edge: () -> Color)

private fun DrawScope.drawPill(track: Color, border: Color, knob: Knob) {
    val round = CornerRadius(size.height / 2f)
    drawRoundRect(color = track, cornerRadius = round)
    val line = 1.dp.toPx()
    drawRoundRect(
        color = border,
        topLeft = Offset(x = line / 2f, y = line / 2f),
        size = Size(width = size.width - line, height = size.height - line),
        cornerRadius = round,
        style = Stroke(width = line),
    )
    val shown = knob.shown()
    if (shown <= HIDDEN) return
    val inset = KNOB_INSET.toPx()
    val scale = POP_FROM + (1f - POP_FROM) * HpEasing.Spring.transform(shown)
    val half = (size.width - inset * 2f) / 2f
    val full = Size(width = half, height = size.height - inset * 2f)
    val drawn = Size(width = full.width * scale, height = full.height * scale)
    val corner = Offset(
        x = inset + half * knob.side() + (full.width - drawn.width) / 2f,
        y = inset + (full.height - drawn.height) / 2f,
    )
    val knobRound = CornerRadius(drawn.height / 2f)
    drawRoundRect(color = knob.fill(), topLeft = corner, size = drawn, cornerRadius = knobRound, alpha = shown)
    val edge = 1.5.dp.toPx()
    drawRoundRect(
        color = knob.edge(),
        topLeft = Offset(x = corner.x + edge / 2f, y = corner.y + edge / 2f),
        size = Size(width = drawn.width - edge, height = drawn.height - edge),
        cornerRadius = knobRound,
        alpha = shown,
        style = Stroke(width = edge),
    )
}

@Composable
private fun rememberKnob(choice: AvoidChoice, habitColor: Color): Knob {
    val motion = HpTheme.motion
    val coral = HpTheme.colors.coral
    val way = rememberKnobWay(choice)
    val isSlip = way.isSlip
    val shown = animateFloatAsState(
        targetValue = if (choice == AvoidChoice.NONE) 0f else 1f,
        animationSpec = motion.motionTween(durationMs = POP_MS, easing = LinearEasing),
        label = "AvoidKnobShown",
    )
    val fill = animateColorAsState(
        targetValue = if (isSlip) coral.copy(alpha = SLIP_FILL) else habitColor,
        animationSpec = motion.fade(durationMs = COLOR_MS),
        label = "AvoidKnobFill",
    )
    val edge = animateColorAsState(
        targetValue = coral.copy(alpha = if (isSlip) SLIP_EDGE else 0f),
        animationSpec = motion.fade(durationMs = COLOR_MS),
        label = "AvoidKnobEdge",
    )
    return remember(way.side, shown, fill, edge) {
        Knob(side = { way.side.value }, shown = { shown.value }, fill = { fill.value }, edge = { edge.value })
    }
}

/** The half the knob is on, or was on last. */
private class KnobWay(val isSlip: Boolean, val side: Animatable<Float, AnimationVector1D>)

private fun sideOf(choice: AvoidChoice): Float = if (choice == AvoidChoice.SLIP) 1f else 0f

@Composable
private fun rememberKnobWay(choice: AvoidChoice): KnobWay {
    val motion = HpTheme.motion
    var lastSide by remember { mutableStateOf(if (choice == AvoidChoice.NONE) AvoidChoice.CLEAN else choice) }
    var wasNone by remember { mutableStateOf(choice == AvoidChoice.NONE) }
    val shown = if (choice == AvoidChoice.NONE) lastSide else choice
    val side = remember { Animatable(sideOf(shown)) }
    LaunchedEffect(choice) {
        val hadNone = wasNone
        wasNone = choice == AvoidChoice.NONE
        if (choice == AvoidChoice.NONE) return@LaunchedEffect
        lastSide = choice
        // It pops up where it is needed and slides only from one half to the other.
        if (hadNone) side.snapTo(sideOf(choice))
        side.animateTo(targetValue = sideOf(choice), animationSpec = motion.slide(durationMs = SLIDE_MS))
    }
    return KnobWay(isSlip = shown == AvoidChoice.SLIP, side = side)
}

/**
 * Clean or Slip on an Avoid habit's Tile (`_AvoidToggle`): two halves of 48 dp with a knob that
 * pops up on the chosen one. Tapping the chosen half again takes the choice back; that is the
 * screen's part. The words show beside the icons only where there is room and [iconsOnly] is off.
 */
@Composable
internal fun AvoidToggle(
    habitName: String,
    habitColor: Color,
    value: Int?,
    locked: Boolean,
    iconsOnly: Boolean,
    onPick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val choice = when {
        value == null -> AvoidChoice.NONE
        value >= CLEAN_VALUE -> AvoidChoice.CLEAN
        value == SLIP_VALUE -> AvoidChoice.SLIP
        else -> AvoidChoice.NONE
    }
    val knob = rememberKnob(choice = choice, habitColor = habitColor)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(TRACK_HEIGHT)
            .graphicsLayer { alpha = if (locked) LOCKED_ALPHA else 1f }
            .drawBehind { drawPill(track = colors.tint, border = colors.lineStrong, knob = knob) },
    ) {
        val clean = choice == AvoidChoice.CLEAN
        val slip = choice == AvoidChoice.SLIP
        AvoidHalf(
            spoken = stringResource(R.string.ui_avoid_clean_cd, habitName),
            on = clean,
            enabled = !locked,
            onClick = { onPick(CLEAN_VALUE) },
        ) {
            HalfFace(
                icon = HpHabitIcons.SHIELD,
                word = stringResource(R.string.ui_avoid_clean).takeUnless { iconsOnly },
                color = if (clean) colors.switchKnob else colors.muted,
            )
        }
        AvoidHalf(
            spoken = stringResource(R.string.ui_avoid_slip_cd, habitName),
            on = slip,
            enabled = !locked,
            onClick = { onPick(SLIP_VALUE) },
        ) {
            HalfFace(
                icon = HpUiIcons.SLIP,
                word = stringResource(R.string.ui_avoid_slip).takeUnless { iconsOnly },
                color = if (slip) colors.coral else colors.muted,
            )
        }
    }
}

@Composable
private fun RowScope.AvoidHalf(
    spoken: String,
    on: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .semantics {
                contentDescription = spoken
                toggleableState = if (on) ToggleableState.On else ToggleableState.Off
            }
            .hpPress(onClick = onClick, enabled = enabled, pressedScale = HALF_PRESSED, haptic = null),
    ) { content() }
}

/** The icon, and [word] where the half is wide enough for it. */
@Composable
private fun HalfFace(icon: HpIconName, word: String?, color: Color) {
    Layout(
        content = {
            HpIcon(icon = icon, size = 18.dp, tint = color, accent = color)
            if (word != null) {
                BasicText(
                    text = word,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = color),
                )
            }
        },
        modifier = Modifier.clearAndSetSemantics {},
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val face = measurables[0].measure(loose)
        val gap = 5.dp.roundToPx()
        val room = (constraints.maxWidth - face.width - gap).coerceAtLeast(0)
        val label = measurables.getOrNull(1)
            ?.takeIf { constraints.maxWidth > HALF_WITH_WORDS.roundToPx() }
            ?.measure(loose.copy(maxWidth = room))
        val width = face.width + if (label != null) gap + label.width else 0
        layout(width = constraints.maxWidth, height = constraints.maxHeight) {
            val left = (constraints.maxWidth - width) / 2
            face.place(x = left, y = (constraints.maxHeight - face.height) / 2)
            label?.place(x = left + face.width + gap, y = (constraints.maxHeight - label.height) / 2)
        }
    }
}
