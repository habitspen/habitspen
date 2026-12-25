package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight

private val CARD_MARGIN = 18.dp
private val CARD_MAX_WIDTH = 480.dp
private val CARD_PADDING = PaddingValues(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 18.dp)
private val CONFIRM_HEIGHT = 54.dp
private val CANCEL_HEIGHT = 48.dp

/**
 * Confirmation card (`HpConfirmOverlay`, stage-b.md §5): at the bottom of the screen with the two
 * answers one above the other. It keeps focus inside its own window; Back, or a tap beside it,
 * closes only the card.
 */
// Reason: the card's words and its two answers are one public contract.
@Suppress("LongParameterList")
@Composable
public fun HpConfirmCard(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    cancelLabel: String? = null,
    destructive: Boolean = false,
) {
    val resolvedCancel = cancelLabel ?: stringResource(R.string.ds_cancel)
    // A dialog is a window of its own, above the whole app and so above the lock too.
    if (LocalHpCovered.current) return
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(dismissOnBackPress = true, usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(onCancel) { detectTapGestures { onCancel() } }
                .padding(CARD_MARGIN),
            contentAlignment = Alignment.BottomCenter,
        ) {
            ConfirmSurface(title = title, body = body, modifier = modifier) {
                HpPillButton(
                    label = confirmLabel,
                    onClick = onConfirm,
                    primary = !destructive,
                    destructive = destructive,
                    modifier = Modifier.fillMaxWidth().heightIn(min = CONFIRM_HEIGHT),
                )
                HpPillButton(
                    label = resolvedCancel,
                    onClick = onCancel,
                    primary = false,
                    modifier = Modifier.fillMaxWidth().padding(top = HpSpace.S).heightIn(min = CANCEL_HEIGHT),
                )
            }
        }
    }
}

@Composable
private fun ConfirmSurface(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    answers: @Composable ColumnScope.() -> Unit,
) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R28)
    Column(
        modifier = modifier
            .widthIn(max = CARD_MAX_WIDTH)
            .fillMaxWidth()
            .semantics { paneTitle = title }
            .pointerInput(Unit) { detectTapGestures {} }
            .hpShadows(shadows = colors.raisedShadows, shape = shape)
            .background(color = colors.sheetBackground, shape = shape)
            .border(width = 1.dp, color = colors.line, shape = shape)
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = HpRadii.R28)
            .verticalScroll(rememberScrollState())
            .padding(CARD_PADDING),
    ) {
        BasicText(
            text = title,
            style = HpType.display(sizeSp = 22f, color = colors.ink, letterSpacingSp = -0.4f),
        )
        BasicText(
            text = body,
            style = HpType.body(color = colors.muted, lineHeightMultiple = BODY_LINE),
            modifier = Modifier.padding(top = HpSpace.S, bottom = HpSpace.L),
        )
        answers()
    }
}

private const val BODY_LINE = 1.45f

/**
 * Unsaved-changes confirmation card (`HpDiscardOverlay`, stage-b.md §5 & §5.1):
 * asks `"Discard unsaved changes?"` with **Keep editing** and **Discard**. [body] names what
 * the editor holds.
 */
@Composable
public fun HpDiscardCard(
    body: String,
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    HpConfirmCard(
        title = stringResource(R.string.ds_discard_title),
        body = body,
        confirmLabel = stringResource(R.string.ds_discard),
        cancelLabel = stringResource(R.string.ds_keep_editing),
        onConfirm = onDiscard,
        onCancel = onKeepEditing,
        destructive = true,
        modifier = modifier,
    )
}
