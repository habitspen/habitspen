package com.habitspen.feature.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private val BUTTON_HEIGHT = 56.dp
private val WAY_OUT_HEIGHT = 48.dp

/**
 * The sheet of one [form], open while there is one. It can't be closed while [isBusy], and what it
 * showed stays on it while it slides away.
 */
@Composable
internal fun <T : Any> FormSheet(form: T?, isBusy: Boolean, onDismiss: () -> Unit, content: @Composable (T) -> Unit) {
    var last by remember { mutableStateOf(form) }
    if (form != null) last = form
    val shown = last ?: return
    HpSheet(visible = form != null, onDismiss = onDismiss, canClose = !isBusy, onClosed = { last = null }) {
        content(shown)
    }
}

/** What a sheet holds, scrolling when the keyboard leaves it too little room. */
@Composable
internal fun SheetColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 14.dp, end = 20.dp, bottom = 24.dp),
        content = content,
    )
}

@Composable
internal fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier.semantics { heading() },
        style = HpType.display(sizeSp = 26f, color = HpTheme.colors.ink, letterSpacingSp = -0.6f),
    )
}

@Composable
internal fun SheetText(text: AnnotatedString, modifier: Modifier = Modifier, isCentred: Boolean = false) {
    BasicText(
        text = text,
        modifier = modifier.fillMaxWidth(),
        style = HpType.body(
            sizeSp = 15f,
            color = HpTheme.colors.muted,
            lineHeightMultiple = 1.45f,
            textAlign = if (isCentred) TextAlign.Center else TextAlign.Start,
        ),
    )
}

/** What is wrong, in red, read out when it appears. */
@Composable
internal fun SheetError(text: String, modifier: Modifier = Modifier) {
    BasicText(
        text = text,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = HpTheme.colors.destructive),
    )
}

/** The one big button of a sheet (`_SheetPrimaryButton`): grey until it can be tapped. */
@Composable
internal fun SheetButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isEnabled: Boolean = true,
    isDestructive: Boolean = false,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R28)
    val fill = when {
        !isEnabled -> colors.line
        isDestructive -> colors.destructive
        else -> colors.reverse
    }
    val ink = when {
        !isEnabled -> colors.muted
        !isDestructive -> colors.reverseInk
        colors.isDark -> colors.switchKnob
        else -> colors.sheetBackground
    }
    val isEdged = isEnabled && !isDestructive && colors.isGlass
    Box(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, enabled = isEnabled, pressedScale = 0.97f)
            .background(color = fill, shape = shape)
            .then(if (isEdged) Modifier.border(1.dp, colors.raisedBorder, shape) else Modifier)
            .heightIn(min = BUTTON_HEIGHT)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center),
        )
    }
}

/** The quiet way out of a sheet. */
@Composable
internal fun SheetWayOut(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().hpPress(onClick = onClick, pressedScale = 0.97f)
            .heightIn(min = WAY_OUT_HEIGHT),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = HpTheme.colors.ink),
        )
    }
}

/**
 * [sentence] with each of [strong] drawn in the ink colour and bold where it first stands, for the
 * one name or number a sentence is about.
 */
@Composable
internal fun emphasised(sentence: String, vararg strong: String): AnnotatedString {
    val style = SpanStyle(fontWeight = FontWeight.Bold, color = HpTheme.colors.ink)
    return buildAnnotatedString {
        var from = 0
        strong.filter { it.isNotEmpty() }.forEach { word ->
            val at = sentence.indexOf(word, startIndex = from)
            if (at >= 0) {
                append(sentence.substring(startIndex = from, endIndex = at))
                withStyle(style) { append(word) }
                from = at + word.length
            }
        }
        append(sentence.substring(from))
    }
}
