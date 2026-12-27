package com.habitspen.feature.journal.writer

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.journal.RichText
import com.habitspen.core.domain.journal.TextMark
import com.habitspen.core.model.INLINE_TAG
import com.habitspen.feature.journal.R
import kotlinx.coroutines.launch

private const val MIN_LINES = 6

/** Holds the body while the writer is in view, so that each key is applied to what the field shows. */
@Stable
internal class BodyHolder(first: RichField) {
    var field: RichField by mutableStateOf(first)
        private set

    /** Told what was before and after each change. */
    var onChange: (RichField, RichField) -> Unit = { _, _ -> }

    fun change(value: TextFieldValue) = take(field.edited(value))

    fun toggle(mark: TextMark) = take(field.toggled(mark))

    fun hash() = take(field.withHash())

    fun newLine() = take(field.withNewLine())

    private fun take(next: RichField) {
        val before = field
        field = next
        onChange(before, next)
    }
}

/**
 * The body: the text without marks, styled as it will read, its tags coloured. The old text field
 * is used because it hands over the text and the cursor together with what the keyboard composes.
 */
// The plan allows either field (stage-c-journal.md §3). Only the older one hands the writer the text,
// the cursor and the word being composed in one call, before they are drawn.
// Reason: that older field is marked as dated.
@Suppress("DEPRECATION")
@Composable
internal fun BodyField(
    field: RichField,
    focus: FocusRequester,
    onValue: (TextFieldValue) -> Unit,
    onNewLine: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val onEnter = rememberEnterAfterCorrection(onNewLine)
    val colors = HpTheme.colors
    val style = HpType.body(
        sizeSp = 19f,
        weight = FontWeight.Normal,
        color = colors.ink,
        letterSpacingSp = HpType.FIELD_SPACING,
        lineHeightMultiple = 1.5f,
    )
    val accent = colors.accentText
    val look = remember(field.rich, accent) { RichLook(field.rich, accent) }
    val hint = stringResource(R.string.journal_body_hint)
    BasicTextField(
        value = field.value,
        onValueChange = onValue,
        modifier = modifier.fillMaxWidth().padding(top = 10.dp).focusRequester(focus).onPreviewKeyEvent(onEnter),
        textStyle = style.forName(field.rich.text),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        minLines = MIN_LINES,
        visualTransformation = look,
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { inner ->
            if (field.rich.text.isEmpty()) {
                BasicText(text = hint, style = style.copy(color = colors.placeholder))
            }
            inner()
        },
    )
}

/**
 * Takes the Enter key and makes the new line one frame later. A keyboard that corrects the word as
 * Enter is pressed (Samsung's does) sends the correction beside the key: with the line made at once,
 * the word stayed as it was typed and the correction arrived below it, a second time.
 */
@Composable
private fun rememberEnterAfterCorrection(onNewLine: () -> Unit): (KeyEvent) -> Boolean {
    val scope = rememberCoroutineScope()
    val newLine by rememberUpdatedState(onNewLine)
    return { event ->
        val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
        if (isEnter && event.type == KeyEventType.KeyDown) {
            scope.launch {
                withFrameNanos { }
                newLine()
            }
        }
        isEnter
    }
}

/** Adds the styles and the tag colour, never a character, so the cursor needs no translation. */
// Reason: the styling of the older text field, which BodyField uses.
@Suppress("DEPRECATION")
private class RichLook(private val rich: RichText, private val tagColor: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val styled = if (text.text == rich.text) styled() else text
        return TransformedText(styled, OffsetMapping.Identity)
    }

    private fun styled(): AnnotatedString = buildAnnotatedString {
        append(rich.text)
        var start = 0
        while (start < rich.text.length) {
            var end = start + 1
            while (end < rich.text.length && sameStyle(one = start, other = end)) end++
            styleAt(start)?.let { addStyle(it, start, end) }
            start = end
        }
        for (tag in INLINE_TAG.findAll(rich.text)) {
            addStyle(
                style = SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold),
                start = tag.range.first,
                end = tag.range.last + 1,
            )
        }
    }

    private fun sameStyle(one: Int, other: Int): Boolean = TextMark.entries.all {
        rich.has(
            it,
            one,
        ) == rich.has(it, other)
    }

    private fun styleAt(index: Int): SpanStyle? {
        val bold = rich.has(TextMark.BOLD, index)
        val italic = rich.has(TextMark.ITALIC, index)
        val underline = rich.has(TextMark.UNDERLINE, index)
        if (!bold && !italic && !underline) return null
        return SpanStyle(
            fontWeight = if (bold) FontWeight.Bold else null,
            fontStyle = if (italic) FontStyle.Italic else null,
            textDecoration = if (underline) TextDecoration.Underline else null,
        )
    }
}
