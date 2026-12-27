package com.habitspen.feature.stats.habit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.rememberEchoedTextState
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.model.clampTypedText

private const val NOTE_SIZE = 15f
private const val NOTE_LINE = 1.45f
private const val MIN_LINES = 2
private const val MAX_LINES = 5
private val NOTE_RADIUS = 18.dp
private val NOTE_PADDING = 14.dp

/** What today's outlined field keeps beside its words on top of its padding. */
private val NOTE_SIDE = 18.dp

/** The field a logged day's note is written in, as today's app draws it (`_DayNoteEditor`). */
@Composable
internal fun NoteField(value: String, onValueChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val state = rememberEchoedTextState(value = value, onValueChange = onValueChange)
    val shape = RoundedCornerShape(NOTE_RADIUS)
    val words = HpType.body(
        sizeSp = NOTE_SIZE,
        color = colors.ink,
        letterSpacingSp = HpType.FIELD_SPACING,
        lineHeightMultiple = NOTE_LINE,
    )
    var focused by remember { mutableStateOf(false) }
    // Compose keeps only the cursor's line above the keyboard: the whole box is asked into view as it rises.
    val box = remember { BringIntoViewRequester() }
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(focused, keyboard) { if (focused) box.bringIntoView() }
    BasicTextField(
        state = state,
        modifier = modifier
            .fillMaxWidth()
            .bringIntoViewRequester(box)
            .testTag("note-field")
            .onFocusChanged { focused = it.isFocused },
        inputTransformation = InputTransformation {
            val typed = asCharSequence().toString()
            val kept = clampTypedText(
                next = typed,
                previous = originalText.toString(),
                softMax = MAX_NOTE,
                hardMax = MAX_NOTE,
            )
            if (kept != typed) replace(start = 0, end = length, text = kept)
        },
        lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = MIN_LINES, maxHeightInLines = MAX_LINES),
        textStyle = words.forName(value),
        cursorBrush = SolidColor(colors.accent),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        decorator = TextFieldDecorator { inner ->
            Box(
                Modifier
                    .background(color = colors.surface, shape = shape)
                    .border(
                        width = if (focused) 2.dp else 1.dp,
                        color = if (focused) colors.accent else colors.hairBorder,
                        shape = shape,
                    )
                    .padding(horizontal = NOTE_SIDE, vertical = NOTE_PADDING),
            ) {
                if (state.text.isEmpty()) BasicText(text = hint, style = words.copy(color = colors.placeholder))
                inner()
            }
        },
    )
}
