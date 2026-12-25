package com.habitspen.feature.auth.reset

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpShadow
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.ui.ScaleDown
import com.habitspen.feature.auth.R
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

private val LEAST_HEIGHT = 64.dp
private val GAP = 8.dp
private val CORNERS = 18.dp
private val CURSOR_WIDTH = 2.5.dp
private val CURSOR_HEIGHT = 24.dp
private val HALO = 3.dp
private val DROP = 26.dp
private val SHAKE = 10.dp
private const val HALO_ALPHA_DARK = 0.22f
private const val HALO_ALPHA_LIGHT = 0.14f
private const val COLOR_MS = 200
private const val DROP_MS = 380
private const val DROP_REDUCED_MS = 120
private const val ACCEPT_STEP_MS = 62L
private const val FAILED_STEP_MS = 44L
private const val SHAKE_MS = 460
private const val SHAKE_TURNS = 6
private const val SHRINK = 0.1f
private const val STRETCH = 0.75f
private const val APPEARS = 2.2f
private const val ACCEPT = "ACCEPT"
private const val FAILED = "FAILED"

/** What one box shows. */
private enum class BoxLook { EMPTY, NEXT, ACCEPTED, FAILED }

/**
 * Six boxes over one number field (stage-e-screens.md §5): the field is what is tapped, what a
 * screen reader finds and what a keyboard fills in; the boxes only draw it.
 */
@Composable
internal fun CodeBoxes(state: CodeUiState, onTyped: (String) -> Unit) {
    val text = rememberEchoedTextState(value = state.code, onValueChange = onTyped)
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    // The field's own cursor is a dot at the top of the boxes, so the keyboard would cover the rest of
    // them on a full page: the whole row is asked into view as the keyboard moves.
    val row = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, keyboard) { if (focused) row.bringIntoView() }
    val isIdle = state.phase == CodePhase.IDLE
    val name = stringResource(R.string.auth_code_field)
    BasicTextField(
        state = text,
        modifier = Modifier
            .fillMaxWidth()
            .shakesWhen(state.phase == CodePhase.FAILED)
            .bringIntoViewRequester(row)
            .focusRequester(focus)
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                contentDescription = name
                contentType = ContentType.SmsOtpCode
            },
        inputTransformation = InputTransformation {
            val typed = asCharSequence().toString()
            if (!isIdle || typed.length > CODE_LENGTH || typed.any { it !in '0'..'9' }) revertAllChanges()
        },
        textStyle = TextStyle(color = Color.Transparent),
        cursorBrush = SolidColor(Color.Transparent),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Number),
        decorator = TextFieldDecorator { inner ->
            Box {
                Boxes(state = state, isFocused = focused)
                // The field's own text stays laid out, unseen, so that the keyboard has its place.
                Box(modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f }) { inner() }
            }
        },
    )
}

@Composable
private fun Boxes(state: CodeUiState, isFocused: Boolean) {
    val wave = wave(state.phase)
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(GAP),
    ) {
        for (i in 0 until CODE_LENGTH) {
            val digit = state.code.getOrNull(i)?.toString().orEmpty()
            val isNext = state.phase == CodePhase.IDLE && isFocused && i == state.code.length
            val (look, shown) = when {
                state.phase == CodePhase.ACCEPTED && wave > i -> BoxLook.ACCEPTED to ACCEPT[i].toString()
                state.phase == CodePhase.FAILED && wave > i -> BoxLook.FAILED to FAILED[i].toString()
                isNext -> BoxLook.NEXT to digit
                else -> BoxLook.EMPTY to digit
            }
            CodeBox(look = look, glyph = shown, modifier = Modifier.weight(1f).fillMaxHeight())
        }
    }
}

/** How many boxes spell ACCEPT or FAILED so far: they come one after another. */
@Composable
private fun wave(phase: CodePhase): Int {
    val isStill = !HpTheme.motion.isFull
    var boxes by remember { mutableIntStateOf(0) }
    LaunchedEffect(phase, isStill) {
        boxes = 0
        if (phase != CodePhase.ACCEPTED && phase != CodePhase.FAILED) return@LaunchedEffect
        if (isStill) {
            boxes = CODE_LENGTH
            return@LaunchedEffect
        }
        val step = if (phase == CodePhase.ACCEPTED) ACCEPT_STEP_MS else FAILED_STEP_MS
        while (boxes < CODE_LENGTH) {
            boxes++
            delay(step)
        }
    }
    return boxes
}

@Composable
private fun CodeBox(look: BoxLook, glyph: String, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CORNERS)
    val spec = HpTheme.motion.fade<Color>(COLOR_MS)
    val fill by animateColorAsState(fillOf(look, colors), spec, label = "fill")
    val line by animateColorAsState(lineOf(look, colors), spec, label = "line")
    val width = when {
        look != BoxLook.EMPTY -> 2.dp
        colors.isDark -> 1.dp
        else -> 0.dp
    }
    Box(
        modifier = modifier
            .hpShadows(if (look == BoxLook.NEXT) halo(colors) else emptyList(), shape)
            .background(color = fill, shape = shape)
            .then(if (width > 0.dp) Modifier.border(width, line, shape) else Modifier)
            .defaultMinSize(minHeight = LEAST_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        if (glyph.isNotEmpty()) {
            key(look, glyph) { DropsIn(fromBelow = look == BoxLook.ACCEPTED) { Glyph(glyph, look) } }
        } else if (look == BoxLook.NEXT) {
            Box(
                modifier = Modifier
                    .width(CURSOR_WIDTH)
                    .height(CURSOR_HEIGHT)
                    .background(color = colors.accent, shape = RoundedCornerShape(CURSOR_WIDTH)),
            )
        }
    }
}

@Composable
private fun Glyph(glyph: String, look: BoxLook) {
    val colors = HpTheme.colors
    val ink = when (look) {
        BoxLook.ACCEPTED -> colors.reverseInk
        BoxLook.FAILED -> colors.destructive
        BoxLook.EMPTY, BoxLook.NEXT -> colors.ink
    }
    ScaleDown {
        BasicText(text = glyph, style = HpType.display(sizeSp = 26f, weight = FontWeight.SemiBold, color = ink))
    }
}

private fun fillOf(look: BoxLook, colors: HpColors): Color = when (look) {
    BoxLook.ACCEPTED -> colors.reverse
    BoxLook.FAILED -> colors.coralBackground
    BoxLook.NEXT -> if (colors.isGlass) colors.raised else colors.background
    BoxLook.EMPTY -> colors.card
}

private fun lineOf(look: BoxLook, colors: HpColors): Color = when (look) {
    BoxLook.ACCEPTED -> colors.reverse
    BoxLook.FAILED -> colors.destructive
    BoxLook.NEXT -> colors.accent
    BoxLook.EMPTY -> colors.hairBorder
}

private fun halo(colors: HpColors): List<HpShadow> {
    val color = colors.accent.copy(alpha = if (colors.isDark) HALO_ALPHA_DARK else HALO_ALPHA_LIGHT)
    return listOf(HpShadow(color = color, blur = 0.dp, spread = HALO, offsetX = 0.dp, offsetY = 0.dp))
}

/** A character landing in its box, from above unless [fromBelow]; with Reduce motion it only fades. */
@Composable
private fun DropsIn(fromBelow: Boolean, content: @Composable () -> Unit) {
    val motion = HpTheme.motion
    val landed = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val spec = if (motion.isFull) {
            motion.motionTween<Float>(DROP_MS, HpEasing.EaseOut)
        } else {
            motion.fade(DROP_REDUCED_MS)
        }
        landed.animateTo(1f, spec)
    }
    Box(
        modifier = Modifier.graphicsLayer {
            val at = landed.value
            val left = if (motion.isFull) 1f - at else 0f
            translationY = (if (fromBelow) 1f else -1f) * DROP.toPx() * left
            scaleX = 1f - SHRINK * left
            scaleY = 1f + STRETCH * left
            alpha = if (motion.isFull) (at * APPEARS).coerceAtMost(1f) else at
        },
    ) {
        content()
    }
}

/** A short side-to-side shake, on a refused code. */
@Composable
private fun Modifier.shakesWhen(isRefused: Boolean): Modifier {
    val motion = HpTheme.motion
    val turn = remember { Animatable(1f) }
    LaunchedEffect(isRefused) {
        if (!isRefused || !motion.isFull) return@LaunchedEffect
        turn.snapTo(0f)
        turn.animateTo(1f, motion.motionTween(SHAKE_MS, LinearEasing))
    }
    return graphicsLayer {
        val t = turn.value
        translationX = (sin(t * PI * SHAKE_TURNS) * (1f - t)).toFloat() * SHAKE.toPx()
    }
}
