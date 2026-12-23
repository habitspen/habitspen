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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.clampTypedText
import com.habitspen.core.model.codePointLength

private const val CHEVRON_ANIM_MS = 220

/**
 * Grouped form section (`HpFormSection` in `hp_form_parts.dart`).
 */
@Composable
public fun HpFormSection(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        HpFieldHeader(title = title, trailing = trailing)
        content()
    }
}

/**
 * Form field header with optional trailing value (`HpFieldHeader` in `hp_form_parts.dart`).
 */
@Composable
public fun HpFieldHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(text = title, style = HpType.label().copy(color = colors.ink))
        if (trailing != null) {
            HpFieldValue(value = trailing)
        }
    }
}

/**
 * Subtle right-aligned field readout (`HpFieldValue` in `hp_form_parts.dart`).
 */
@Composable
public fun HpFieldValue(value: String, modifier: Modifier = Modifier) {
    BasicText(text = value, modifier = modifier, style = HpType.caption().copy(color = HpTheme.colors.muted))
}

/**
 * Expandable secondary form section (`HpMoreOptions` in `hp_form_parts.dart`).
 */
@Composable
public fun HpMoreOptions(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val label = stringResource(if (expanded) R.string.ds_fewer_options else R.string.ds_more_options)
    val stateLabel = stringResource(if (expanded) R.string.ds_expanded else R.string.ds_folded)
    val rotation = animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = motion.motionTween(durationMs = CHEVRON_ANIM_MS),
        label = "HpMoreOptionsChevron",
    )
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.S)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .semantics { stateDescription = stateLabel }
                .hpPress(onClick = onToggle, haptic = HapticTick.LIGHT)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.XS),
        ) {
            BasicText(text = label, style = HpType.label().copy(color = colors.accentText))
            HpIcon(
                icon = HpUiIcons.DOWN,
                size = 16.dp,
                tint = colors.accentText,
                modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = motion.fade()) + expandVertically(animationSpec = motion.slide()),
            exit = fadeOut(animationSpec = motion.fade()) + shrinkVertically(animationSpec = motion.slide()),
        ) {
            content()
        }
    }
}

/**
 * Soft-capped text input (`HpNameInput` in `hp_controls.dart`, stage-b.md §5):
 * counts Unicode code points with `:core:model`'s [clampTypedText], keeps cursor position, and
 * shows a calm caption whenever an existing saved value exceeds [softMax].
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
) {
    val colors = HpTheme.colors
    val state = rememberTextFieldState(initialText = value)
    val latestValue by rememberUpdatedState(value)
    val latestOnChange by rememberUpdatedState(onValueChange)
    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { current ->
            if (current != latestValue) latestOnChange(current)
        }
    }
    val overSoft = value.codePointLength() > softMax

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .background(color = colors.panel, shape = RoundedCornerShape(HpRadii.R14))
                .border(width = 1.dp, color = colors.line, shape = RoundedCornerShape(HpRadii.R14))
                .padding(horizontal = HpSpace.M, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                state = state,
                inputTransformation = softCapInputTransformation(softMax = softMax, hardMax = hardMax),
                lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
                textStyle = HpType.body().copy(color = colors.ink),
                cursorBrush = SolidColor(colors.accent),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                onKeyboardAction = onImeAction?.let { action -> KeyboardActionHandler { action() } },
                modifier = Modifier.fillMaxWidth(),
                decorator = TextFieldDecorator { inner ->
                    if (state.text.isEmpty()) {
                        BasicText(text = placeholder, style = HpType.body().copy(color = colors.placeholder))
                    }
                    inner()
                },
            )
        }
        if (overSoft) {
            BasicText(
                text = pluralStringResource(
                    id = R.plurals.ds_name_over_soft_limit,
                    count = softMax,
                    softMax,
                ),
                style = HpType.caption().copy(color = colors.muted),
            )
        }
    }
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

/**
 * Foldable section / group heading (`group_ui.dart`, stage-b.md §5):
 * 48 dp tall, announces `"expanded"` or `"folded"`, and supports an optional edit pencil action.
 */
@Composable
public fun HpFoldHeading(
    title: String,
    count: Int,
    folded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onEdit: (() -> Unit)? = null,
) {
    val colors = HpTheme.colors
    val motion = HpTheme.motion
    val stateLabel = stringResource(if (folded) R.string.ds_folded else R.string.ds_expanded)
    val rotation = animateFloatAsState(
        targetValue = if (folded) -90f else 0f,
        animationSpec = motion.motionTween(durationMs = CHEVRON_ANIM_MS),
        label = "HpFoldChevron",
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.XS),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp)
                .semantics { stateDescription = stateLabel }
                .hpPress(onClick = onToggle, pressedScale = 0.98f, haptic = HapticTick.LIGHT)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
        ) {
            HpIcon(
                icon = HpUiIcons.DOWN,
                size = 16.dp,
                tint = colors.muted,
                modifier = Modifier.graphicsLayer { rotationZ = rotation.value },
            )
            BasicText(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.label().copy(color = colors.ink),
                modifier = Modifier.weight(weight = 1f, fill = false),
            )
            BasicText(text = count.toString(), style = HpType.caption().copy(color = colors.muted))
        }
        if (onEdit != null) {
            HpCircleButton(
                icon = HpHabitIcons.PENCIL,
                contentDescription = stringResource(R.string.ds_edit_group, title),
                onClick = onEdit,
                diameter = 36.dp,
                iconSize = 16.dp,
            )
        }
    }
}
