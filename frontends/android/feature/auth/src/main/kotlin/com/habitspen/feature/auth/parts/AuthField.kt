package com.habitspen.feature.auth.parts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.icons.HpEyeIcon
import com.habitspen.core.designsystem.theme.HpShadow
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.takeCodePoints
import com.habitspen.feature.auth.R

private val LEAST_HEIGHT = 64.dp
private val CORNERS = 20.dp
private val HALO = 4.dp
private const val HALO_ALPHA_DARK = 0.22f
private const val HALO_ALPHA_LIGHT = 0.14f
private const val WRONG_HALO_ALPHA_LIGHT = 0.12f
private const val DOT = '\u2022'

/** What a field is for: its words, and what the keyboard and a password manager are told. */
internal class FieldSpec(
    val label: String,
    val hint: String,
    val keyboard: KeyboardType = KeyboardType.Text,
    val action: ImeAction = ImeAction.Next,
    val capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    val contentType: ContentType? = null,
    /** The most characters taken, or no limit of its own. */
    val maxLength: Int? = null,
)

private class Look(val focused: Boolean, val invalid: Boolean)

/**
 * A field 64 high with its label inside at the top (`HpAuthField`): an accent line and a soft ring
 * while it has the focus, the colour of deleting while it is wrong. It grows with the text size.
 */
@Composable
internal fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    spec: FieldSpec,
    modifier: Modifier = Modifier,
    invalid: Boolean = false,
    onDone: () -> Unit = {},
    onFocusLost: () -> Unit = {},
) {
    val state = rememberEchoedTextState(value = value, onValueChange = onValueChange)
    var focused by remember { mutableStateOf(false) }
    val limit = spec.maxLength
    BasicTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged {
                if (focused && !it.isFocused) onFocusLost()
                focused = it.isFocused
            }
            .semantics { spec.contentType?.let { type -> contentType = type } },
        inputTransformation = limit?.let {
            InputTransformation {
                val typed = asCharSequence().toString()
                val kept = typed.takeCodePoints(it)
                if (kept.length < typed.length) replace(start = kept.length, end = length, text = "")
            }
        },
        textStyle = typedStyle(),
        cursorBrush = SolidColor(HpTheme.colors.accent),
        lineLimits = TextFieldLineLimits.SingleLine,
        keyboardOptions = KeyboardOptions(
            capitalization = spec.capitalization,
            autoCorrectEnabled = false,
            keyboardType = spec.keyboard,
            imeAction = spec.action,
        ),
        onKeyboardAction = handler(spec.action, onDone),
        decorator = TextFieldDecorator { inner ->
            FieldBox(look = Look(focused, invalid), label = spec.label) {
                if (state.text.isEmpty()) BasicText(text = spec.hint, style = hintStyle(), maxLines = 1)
                inner()
            }
        },
    )
}

/** The same field for a password: dots, and a round eye that shows what was typed. */
@Composable
internal fun AuthPasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    spec: FieldSpec,
    modifier: Modifier = Modifier,
    invalid: Boolean = false,
    onDone: () -> Unit = {},
) {
    val state = rememberEchoedTextState(value = value, onValueChange = onValueChange)
    var focused by remember { mutableStateOf(false) }
    var shown by rememberSaveable { mutableStateOf(false) }
    BasicSecureTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused }
            .semantics {
                spec.contentType?.let { type -> contentType = type }
                // Accessibility services get dots, as from any Android password box: Compose's own
                // field hands them the characters themselves. Autofill reads another property.
                if (!shown) editableText = AnnotatedString("$DOT".repeat(state.text.length))
            },
        textStyle = if (shown) typedStyle() else dotStyle(HpTheme.colors.ink),
        cursorBrush = SolidColor(HpTheme.colors.accent),
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Password,
            imeAction = spec.action,
        ),
        onKeyboardAction = handler(spec.action, onDone),
        textObfuscationMode = if (shown) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        textObfuscationCharacter = DOT,
        decorator = TextFieldDecorator { inner ->
            FieldBox(
                look = Look(focused, invalid),
                label = spec.label,
                trailing = { Eye(shown = shown, onClick = { shown = !shown }) },
            ) {
                if (state.text.isEmpty()) {
                    BasicText(text = spec.hint, style = dotStyle(HpTheme.colors.placeholder), maxLines = 1)
                }
                inner()
            }
        },
    )
}

private fun handler(action: ImeAction, onDone: () -> Unit): KeyboardActionHandler? =
    if (action == ImeAction.Done) KeyboardActionHandler { onDone() } else null

@Composable
private fun typedStyle(): TextStyle = HpType.body(
    sizeSp = 17f,
    color = HpTheme.colors.ink,
    letterSpacingSp = HpType.FIELD_SPACING,
    lineHeightMultiple = 1.25f,
)

@Composable
private fun hintStyle(): TextStyle = typedStyle().copy(color = HpTheme.colors.placeholder)

// Outfit's bullet at 20 is about 4.5 wide; Urbanist's would be a tiny speck.
@Composable
@ReadOnlyComposable
private fun dotStyle(color: Color): TextStyle = HpType.display(
    sizeSp = 20f,
    color = color,
    letterSpacingSp = 3.2f,
    lineHeightMultiple = 17f * 1.25f / 20f,
)

@Composable
private fun FieldBox(
    look: Look,
    label: String,
    trailing: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CORNERS)
    val line = when {
        look.invalid -> colors.destructive
        look.focused -> colors.accent
        colors.isDark -> colors.hairBorder
        else -> Color.Transparent
    }
    val labelColor = when {
        look.invalid -> colors.destructive
        look.focused -> colors.accentText
        else -> colors.muted
    }
    val fill = when {
        !look.focused -> colors.card
        colors.isGlass -> colors.raised
        else -> colors.background
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpShadows(if (look.focused) halo(look.invalid) else emptyList(), shape)
            .background(color = fill, shape = shape)
            .border(width = if (look.invalid || look.focused) 2.dp else 1.dp, color = line, shape = shape)
            .hpTopHighlight(colors.hairTopHighlight, CORNERS)
            .defaultMinSize(minHeight = LEAST_HEIGHT)
            .padding(start = 18.dp, end = if (trailing == null) 18.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(top = 8.dp, bottom = 6.dp)) {
            BasicText(
                text = label,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = labelColor,
                    lineHeightMultiple = 1.15f,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Box { content() }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun halo(invalid: Boolean): List<HpShadow> {
    val colors = HpTheme.colors
    val color = if (invalid) {
        colors.destructive.copy(alpha = if (colors.isDark) HALO_ALPHA_DARK else WRONG_HALO_ALPHA_LIGHT)
    } else {
        colors.accent.copy(alpha = if (colors.isDark) HALO_ALPHA_DARK else HALO_ALPHA_LIGHT)
    }
    return listOf(HpShadow(color = color, blur = 0.dp, spread = HALO, offsetX = 0.dp, offsetY = 0.dp))
}

@Composable
private fun Eye(shown: Boolean, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val circle = if (colors.isDark) colors.raised else colors.background
    val name = stringResource(if (shown) R.string.auth_hide_password else R.string.auth_show_password)
    Box(
        modifier = Modifier
            .hpPress(onClick = onClick, pressedScale = 0.95f)
            .semantics {
                contentDescription = name
                toggleableState = ToggleableState(shown)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(color = circle, shape = CircleShape)
                .then(if (colors.isDark) Modifier.border(1.dp, colors.hairBorder, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            HpEyeIcon(obscured = !shown, color = colors.ink, backgroundColor = circle)
        }
    }
}
