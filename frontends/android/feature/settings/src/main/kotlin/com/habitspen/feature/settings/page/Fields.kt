package com.habitspen.feature.settings.page

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpEyeIcon
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.settings.R

private val FIELD_RADIUS = 20.dp
private val FIELD_HEIGHT = 64.dp
private val HALO = 4.dp
private const val EDGE_MS = 200
private const val HALO_ALPHA = 0.14f
private const val HALO_ALPHA_DARK = 0.22f
private const val INVALID_HALO_ALPHA = 0.12f
private const val DOT = '•'

/** How a field is typed into: its keyboard, its action key and what that key does. */
internal class FieldKeys(
    val keyboard: KeyboardType = KeyboardType.Text,
    val action: ImeAction = ImeAction.Next,
    val onDone: () -> Unit = {},
)

/**
 * The state of a field in a sheet, handing on what is typed. Never saveable: a password or a code
 * stays out of what Android keeps of the app (C43).
 */
@Composable
internal fun rememberFieldState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val state = remember { TextFieldState(initialText = value) }
    val report by rememberUpdatedState(onValueChange)
    val initial = remember { value }
    LaunchedEffect(state) {
        var last = initial
        snapshotFlow { state.text.toString() }.collect { typed ->
            if (typed != last) {
                last = typed
                report(typed)
            }
        }
    }
    return state
}

/** A field with its name inside, above what is typed (`HpAuthField`). */
// Reason: the field's words, its state and its two marks are one contract.
@Suppress("LongParameterList")
@Composable
internal fun SheetField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    hint: String = "",
    isInvalid: Boolean = false,
    keys: FieldKeys = FieldKeys(),
    onLeave: () -> Unit = {},
    limit: InputTransformation? = null,
) {
    val state = rememberFieldState(value, onValueChange)
    val edge = rememberFieldEdge(isInvalid, onLeave)
    BasicTextField(
        inputTransformation = limit,
        state = state,
        lineLimits = TextFieldLineLimits.SingleLine,
        textStyle = typedStyle(),
        cursorBrush = SolidColor(HpTheme.colors.accent),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None,
            autoCorrectEnabled = false,
            keyboardType = keys.keyboard,
            imeAction = keys.action,
        ),
        onKeyboardAction = keys.handler(),
        modifier = modifier.fillMaxWidth().then(edge.watch),
        decorator = TextFieldDecorator { inner ->
            FieldBox(edge = edge, label = label, hint = hint, isEmpty = state.text.isEmpty(), inner = inner)
        },
    )
}

/** The same field for a password, with the eye that shows it (`HpPasswordField`). */
// Reason: as above.
@Suppress("LongParameterList")
@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keys: FieldKeys = FieldKeys(),
    onLeave: () -> Unit = {},
) {
    val state = rememberFieldState(value, onValueChange)
    val edge = rememberFieldEdge(isInvalid = false, onLeave = onLeave)
    var isShown by remember { mutableStateOf(false) }
    val colors = HpTheme.colors
    BasicSecureTextField(
        state = state,
        textStyle = if (isShown) typedStyle() else dotStyle(colors.ink),
        cursorBrush = SolidColor(colors.accent),
        textObfuscationMode = if (isShown) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        textObfuscationCharacter = DOT,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = keys.action,
        ),
        onKeyboardAction = keys.handler(),
        modifier = modifier.fillMaxWidth().then(edge.watch).handOutDots(state, isShown),
        decorator = TextFieldDecorator { inner ->
            FieldBox(
                edge = edge,
                label = label,
                hint = "$DOT".repeat(HINT_DOTS),
                isEmpty = state.text.isEmpty(),
                inner = inner,
                hintStyle = dotStyle(colors.placeholder),
            ) {
                Eye(isShown = isShown, onClick = { isShown = !isShown })
            }
        },
    )
}

private const val HINT_DOTS = 8

/**
 * While the password is hidden, accessibility services get dots, as from any Android password box.
 * Compose's own field hands them the characters themselves.
 */
private fun Modifier.handOutDots(state: TextFieldState, isShown: Boolean): Modifier = semantics {
    if (!isShown) editableText = AnnotatedString("$DOT".repeat(state.text.length))
}

/** A field that only takes a name of [maxLength] characters at most, without a label inside. */
internal fun nameLimit(maxLength: Int): InputTransformation = InputTransformation.maxLengthReject(maxLength)

private fun FieldKeys.handler(): KeyboardActionHandler? =
    if (action == ImeAction.Done) KeyboardActionHandler { onDone() } else null

@Composable
private fun typedStyle(): TextStyle = HpType.body(
    sizeSp = 17f,
    color = HpTheme.colors.ink,
    letterSpacingSp = HpType.FIELD_SPACING,
    lineHeightMultiple = 1.25f,
)

@Composable
private fun dotStyle(color: Color): TextStyle = HpType.display(
    sizeSp = 20f,
    weight = FontWeight.SemiBold,
    color = color,
    letterSpacingSp = 3.2f,
    lineHeightMultiple = 1.06f,
)

/** What the field's edge says: wrong, typed into, or neither. */
private class FieldEdge(val isFocused: Boolean, val isInvalid: Boolean, val watch: Modifier)

@Composable
private fun rememberFieldEdge(isInvalid: Boolean, onLeave: () -> Unit): FieldEdge {
    var isFocused by remember { mutableStateOf(false) }
    var wasFocused by remember { mutableStateOf(false) }
    val leave by rememberUpdatedState(onLeave)
    val watch = Modifier.onFocusChanged {
        isFocused = it.isFocused
        if (it.isFocused) {
            wasFocused = true
        } else if (wasFocused) {
            leave()
        }
    }
    return FieldEdge(isFocused = isFocused, isInvalid = isInvalid, watch = watch)
}

@Composable
private fun lineColour(edge: FieldEdge): Color {
    val colors = HpTheme.colors
    return when {
        edge.isInvalid -> colors.destructive
        edge.isFocused -> colors.accent
        colors.isDark -> colors.hairBorder
        else -> Color.Transparent
    }
}

/** The soft ring around the field being typed into. */
@Composable
private fun haloColour(edge: FieldEdge): Color {
    val colors = HpTheme.colors
    if (!edge.isFocused) return Color.Transparent
    val light = if (edge.isInvalid) INVALID_HALO_ALPHA else HALO_ALPHA
    val tint = if (edge.isInvalid) colors.destructive else colors.accent
    return tint.copy(alpha = if (colors.isDark) HALO_ALPHA_DARK else light)
}

@Composable
private fun fillColour(edge: FieldEdge): Color {
    val colors = HpTheme.colors
    return when {
        !edge.isFocused -> colors.card
        colors.isGlass -> colors.raised
        else -> colors.background
    }
}

// Reason: the box draws the words around one field.
@Suppress("LongParameterList")
@Composable
private fun FieldBox(
    edge: FieldEdge,
    label: String,
    hint: String,
    isEmpty: Boolean,
    inner: @Composable () -> Unit,
    hintStyle: TextStyle = typedStyle().copy(color = HpTheme.colors.placeholder),
    trailing: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(FIELD_RADIUS)
    val animatedLine by animateColorAsState(lineColour(edge), HpTheme.motion.fade(durationMs = EDGE_MS), "FieldLine")
    val halo = haloColour(edge)
    val fill = fillColour(edge)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val spread = HALO.toPx()
                drawRoundRect(
                    color = halo,
                    topLeft = Offset(x = -spread, y = -spread),
                    size = Size(width = size.width + spread * 2, height = size.height + spread * 2),
                    cornerRadius = CornerRadius(FIELD_RADIUS.toPx() + spread),
                )
            }
            .background(color = fill, shape = shape)
            .border(width = if (edge.isInvalid || edge.isFocused) 2.dp else 1.dp, color = animatedLine, shape = shape)
            .heightIn(min = FIELD_HEIGHT)
            .hpInsideEdge()
            .padding(start = 18.dp, end = if (trailing != null) 8.dp else 18.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = label,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = labelColour(edge),
                    lineHeightMultiple = 1.15f,
                ),
            )
            Box(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                if (isEmpty && hint.isNotEmpty()) BasicText(text = hint, maxLines = 1, style = hintStyle)
                inner()
            }
        }
        if (trailing != null) {
            Box(modifier = Modifier.padding(start = 8.dp)) { trailing() }
        }
    }
}

@Composable
private fun labelColour(edge: FieldEdge): Color = when {
    edge.isInvalid -> HpTheme.colors.destructive
    edge.isFocused -> HpTheme.colors.accentText
    else -> HpTheme.colors.muted
}

@Composable
private fun Eye(isShown: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val circle = if (colors.isDark) colors.raised else colors.background
    val spoken = stringResource(if (isShown) R.string.settings_hide_password else R.string.settings_show_password)
    Box(
        modifier = Modifier
            .hpPress(onClick = onClick, pressedScale = 0.95f)
            .semantics {
                contentDescription = spoken
                toggleableState = ToggleableState(isShown)
            },
        contentAlignment = Alignment.Center,
    ) {
        val ring = if (colors.isDark) Modifier.border(1.dp, colors.hairBorder, CircleShape) else Modifier
        Box(
            modifier = Modifier.size(44.dp).background(circle, CircleShape).then(ring),
            contentAlignment = Alignment.Center,
        ) {
            HpEyeIcon(obscured = !isShown, color = colors.ink, backgroundColor = circle)
        }
    }
}
