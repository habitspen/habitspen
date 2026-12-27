package com.habitspen.feature.settings.page

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitspen.core.designsystem.controls.HpDialogShade
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.controls.LocalHpCovered
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType

private val MARGIN = 18.dp
private val MAX_WIDTH = 480.dp
private const val WAITING = 0.45f

/**
 * What the card's first answer is called and whether it takes something away for good. While it
 * [isBusy] a ring turns beside it and neither answer takes a tap. A [isCancelQuiet] way out is grey.
 */
internal class ConfirmAnswer(
    val label: String,
    val isDestructive: Boolean = false,
    val isEnabled: Boolean = true,
    val isBusy: Boolean = false,
    val isCancelQuiet: Boolean = false,
)

/**
 * A confirmation at the bottom of the screen (`_confirmGuestAction`, `_SignOutDialog`): the
 * question, what [extra] adds, the answer, and a quiet way out. Back or a tap beside it takes the
 * way out.
 */
// Reason: the card's words, its two answers and its extra button are one contract.
@Suppress("LongParameterList")
@Composable
internal fun ConfirmCard(
    title: String,
    body: AnnotatedString,
    answer: ConfirmAnswer,
    cancel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    // A window of its own would lie above the lock (stage-d.md §4.5).
    if (LocalHpCovered.current) return
    val wayOut: () -> Unit = { if (!answer.isBusy) onCancel() }
    Dialog(onDismissRequest = wayOut, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        HpDialogShade()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(wayOut) { detectTapGestures { wayOut() } }
                .navigationBarsPadding()
                .padding(MARGIN),
            contentAlignment = Alignment.BottomCenter,
        ) {
            CardSurface(title = title) {
                BasicText(
                    text = title,
                    style = HpType.display(sizeSp = 22f, color = HpTheme.colors.ink, letterSpacingSp = -0.4f),
                )
                BasicText(
                    text = body,
                    style = HpType.body(color = HpTheme.colors.muted, lineHeightMultiple = 1.45f),
                    modifier = Modifier.padding(top = 10.dp),
                )
                extra()
                AnswerButton(answer = answer, onClick = onConfirm, modifier = Modifier.padding(top = 18.dp))
                WayOut(
                    label = cancel,
                    isQuiet = answer.isCancelQuiet,
                    onClick = wayOut,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun CardSurface(title: String, content: @Composable ColumnScope.() -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R28)
    Column(
        modifier = Modifier
            .widthIn(max = MAX_WIDTH)
            .fillMaxWidth()
            .semantics { paneTitle = title }
            // Taps on the card itself don't close it.
            .pointerInput(Unit) { detectTapGestures {} }
            .background(color = colors.sheetBackground, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 16.dp),
        content = content,
    )
}

@Composable
private fun AnswerButton(answer: ConfirmAnswer, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R28)
    val fill = if (answer.isDestructive) colors.destructive else colors.reverse
    // On the red fill the letters are the ground's own colour: near black when dark, white when light.
    val ink = when {
        !answer.isDestructive -> colors.reverseInk
        colors.isDark -> colors.switchKnob
        else -> colors.sheetBackground
    }
    val takesTaps = answer.isEnabled && !answer.isBusy
    Box(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (answer.isEnabled) 1f else WAITING)
            .hpPress(onClick = onClick, enabled = takesTaps)
            .background(color = fill, shape = shape)
            .then(
                if (colors.isGlass && !answer.isDestructive) {
                    Modifier.border(width = 1.dp, color = colors.raisedBorder, shape = shape)
                } else {
                    Modifier
                },
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (answer.isBusy) HpSpinner(size = 18.dp, strokeWidth = 2.dp, color = ink)
            BasicText(
                text = answer.label,
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center),
            )
        }
    }
}

@Composable
private fun WayOut(label: String, isQuiet: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Box(
        modifier = modifier.fillMaxWidth().hpPress(onClick = onClick).heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text = label,
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.Bold,
                color = if (isQuiet) colors.muted else colors.ink,
                textAlign = TextAlign.Center,
            ),
        )
    }
}
