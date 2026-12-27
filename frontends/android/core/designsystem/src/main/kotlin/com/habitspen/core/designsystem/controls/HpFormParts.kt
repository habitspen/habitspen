package com.habitspen.core.designsystem.controls

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.clampTypedText
import com.habitspen.core.model.codePointLength

private const val CHEVRON_ANIM_MS = 220

/**
 * One labelled part of an editor (`HpFormSection` in `hp_form_parts.dart`): its label with an
 * optional value on the right, the control, and an optional one-line [hint] under it.
 */
// Reason: a section's label, value, hint and content are one public contract.
@Suppress("LongParameterList")
@Composable
public fun HpFormSection(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingMuted: Boolean = false,
    hint: String? = null,
    hintIsError: Boolean = false,
    titleGap: Dp = HpSpace.M,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        HpFieldHeader(title = title, trailing = trailing, trailingMuted = trailingMuted)
        Spacer(modifier = Modifier.height(titleGap))
        content()
        if (hint != null) {
            BasicText(
                text = hint,
                style = HpType.body(
                    sizeSp = 14f,
                    weight = if (hintIsError) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (hintIsError) colors.destructive else colors.muted,
                ),
                modifier = Modifier.padding(start = HpSpace.XS, end = HpSpace.XS, top = HpSpace.S),
            )
        }
    }
}

/**
 * Form field label with an optional value on the right (`HpFieldHeader` in `hp_controls.dart`).
 */
@Composable
public fun HpFieldHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    trailingMuted: Boolean = false,
) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.muted),
            modifier = Modifier.weight(weight = 1f, fill = false),
        )
        if (trailing != null) {
            HpFieldValue(
                value = trailing,
                muted = trailingMuted,
                modifier = Modifier.weight(weight = 1f, fill = false).padding(start = HpSpace.S),
            )
        }
    }
}

/**
 * A value shown on the right of a section's label (`HpFieldValue` in `hp_form_parts.dart`).
 */
@Composable
public fun HpFieldValue(value: String, modifier: Modifier = Modifier, muted: Boolean = false) {
    val colors = HpTheme.colors
    BasicText(
        text = value,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = if (muted) colors.muted else colors.ink),
        modifier = modifier,
    )
}

/**
 * The "More options" card and its fold (`HpMoreOptions` in `hp_form_parts.dart`). Folded, it says
 * in [summary] what the less-used settings are set to.
 */
@Composable
public fun HpMoreOptions(
    expanded: Boolean,
    onToggle: () -> Unit,
    summary: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val motion = HpTheme.motion
    Column(modifier = modifier.fillMaxWidth()) {
        MoreOptionsCard(expanded = expanded, summary = summary, onToggle = onToggle)
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = motion.fade()) + expandVertically(animationSpec = motion.slide()),
            exit = fadeOut(animationSpec = motion.fade()) + shrinkVertically(animationSpec = motion.slide()),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(top = HpSpace.L), content = content)
        }
    }
}

@Composable
private fun MoreOptionsCard(expanded: Boolean, summary: String, onToggle: () -> Unit) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val title = stringResource(if (expanded) R.string.ds_fewer_options else R.string.ds_more_options)
    val stateLabel = stringResource(if (expanded) R.string.ds_expanded else R.string.ds_folded)
    val rotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.motionTween(durationMs = CHEVRON_ANIM_MS),
        label = "HpMoreOptionsChevron",
    )
    val shape = RoundedCornerShape(HpRadii.R20)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { stateDescription = stateLabel }
            .hpPress(onClick = onToggle, pressedScale = 0.98f)
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .heightIn(min = 60.dp)
            .hpInsideEdge()
            .padding(start = HpSpace.L, top = HpSpace.M, end = HpSpace.M, bottom = HpSpace.M),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = HpType.body(
                    weight = FontWeight.Bold,
                    color = colors.ink,
                    lineHeightMultiple = HpType.INHERITED_LINE,
                ),
            )
            if (!expanded) {
                BasicText(
                    text = summary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(
                        sizeSp = 14f,
                        weight = FontWeight.Medium,
                        color = colors.muted,
                        lineHeightMultiple = HpType.INHERITED_LINE,
                    ).forName(summary),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        HpIcon(
            icon = HpUiIcons.DOWN,
            size = 20.dp,
            tint = colors.muted,
            modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
        )
    }
}

/**
 * Soft-capped text input (`HpNameInput` in `hp_controls.dart`, stage-b.md §5):
 * counts Unicode code points with `:core:model`'s [clampTypedText], keeps cursor position, and
 * shows a calm caption whenever an existing saved value exceeds [softMax]. [large] is the title box
 * a habit's name is typed into.
 */
@Composable
public fun HpNameInput(
    value: String,
    onValueChange: (String) -> Unit,
    softMax: Int,
    hardMax: Int,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    imeAction: ImeAction = ImeAction.Done,
    onImeAction: (() -> Unit)? = null,
    large: Boolean = false,
) {
    val colors = HpTheme.colors
    val state = rememberEchoedTextState(value = value, onValueChange = onValueChange)
    val overSoft = value.codePointLength() > softMax
    val textStyle = nameTextStyle(large)
    val hintStyle = textStyle.copy(color = colors.placeholder, fontWeight = FontWeight.Medium)
    var focused by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
        Box(
            modifier = Modifier.nameBox(focused = focused, card = colors.card, accent = colors.accent),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                state = state,
                inputTransformation = softCapInputTransformation(softMax = softMax, hardMax = hardMax),
                lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
                textStyle = textStyle,
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = imeAction,
                ),
                onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
                decorator = TextFieldDecorator { inner ->
                    if (state.text.isEmpty()) {
                        BasicText(text = placeholder, style = hintStyle)
                    }
                    inner()
                },
            )
        }
        if (overSoft) OverSoftCaption(softMax = softMax)
    }
}

@Composable
private fun nameTextStyle(large: Boolean): TextStyle = if (large) {
    HpType.display(
        sizeSp = 22f,
        weight = FontWeight.SemiBold,
        color = HpTheme.colors.ink,
        letterSpacingSp = -0.4f,
        lineHeightMultiple = HpType.FIELD_LINE,
    )
} else {
    HpType.body(
        sizeSp = 16f,
        weight = FontWeight.SemiBold,
        color = HpTheme.colors.ink,
        letterSpacingSp = 0.5f,
        lineHeightMultiple = HpType.FIELD_LINE,
    )
}

/** The box a name is typed into, ringed in the accent colour while it has the focus. */
private fun Modifier.nameBox(focused: Boolean, card: Color, accent: Color): Modifier {
    val shape = RoundedCornerShape(HpRadii.R18)
    return fillMaxWidth()
        .defaultMinSize(minHeight = 48.dp)
        .background(color = card, shape = shape)
        .border(
            width = if (focused) 2.dp else 0.dp,
            color = if (focused) accent else Color.Transparent,
            shape = shape,
        )
        .padding(horizontal = HpSpace.PAGE_PADDING, vertical = 14.dp)
}

/**
 * The state of a text field whose [value] is kept by a ViewModel: what comes back late as an echo of
 * what was typed leaves the field and its caret alone. What was typed and handed on, but has not
 * come back yet, is remembered: a late answer must not overwrite what was typed since.
 */
@Composable
public fun rememberEchoedTextState(value: String, onValueChange: (String) -> Unit): TextFieldState {
    val state = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    val reported = remember { ArrayDeque<String>() }
    LaunchedEffect(value) {
        val echo = reported.indexOf(value)
        if (echo >= 0) {
            repeat(echo + 1) { reported.removeFirst() }
        } else if (state.text.toString() != value) {
            reported.clear()
            state.setTextAndPlaceCursorAtEnd(value)
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != (reported.lastOrNull() ?: latestValue)) {
                reported.addLast(current)
                latestOnChange(current)
            }
        }
    }
    return state
}

/** Said under a name saved longer than the field now allows. */
@Composable
private fun OverSoftCaption(softMax: Int) {
    BasicText(
        text = pluralStringResource(id = R.plurals.ds_name_over_soft_limit, count = softMax, softMax),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = HpTheme.colors.muted),
        modifier = Modifier.padding(horizontal = HpSpace.XS, vertical = HpSpace.XS),
    )
}

private fun softCapInputTransformation(softMax: Int, hardMax: Int): InputTransformation = InputTransformation {
    val proposed = asCharSequence().toString()
    val clamped = clampTypedText(
        next = proposed,
        previous = originalText.toString(),
        softMax = softMax,
        hardMax = hardMax,
    )
    if (clamped != proposed) {
        replace(start = 0, end = length, text = clamped)
    }
}
