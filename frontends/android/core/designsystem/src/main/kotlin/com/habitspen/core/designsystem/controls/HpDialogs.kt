package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.habitspen.core.designsystem.R
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpSurface
import com.habitspen.core.designsystem.theme.hpTopHighlight

private val CARD_MARGIN = 18.dp
private val CARD_MAX_WIDTH = 480.dp
private val CARD_PADDING = PaddingValues(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 18.dp)
private val CONFIRM_HEIGHT = 54.dp
private val CANCEL_HEIGHT = 48.dp
private val LIGHT_VEIL = Color(0xDDFFFFFF)
private val DARK_VEIL = Color(0xCC000000)
private val DARK_DANGER = Color(0xFFDC2626)

/**
 * A question before something is lost (`HpConfirmOverlay`, stage-b.md §5): the card at the bottom of
 * the screen with the two answers one above the other, and behind it the sheet it was asked in,
 * turned pale. It keeps focus inside its own window; Back, or a tap beside it, closes only the card.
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
) {
    val resolvedCancel = cancelLabel ?: stringResource(R.string.ds_cancel)
    // A dialog is a window of its own, above the whole app and so above the lock too.
    if (LocalHpCovered.current) return
    val sheetHeight = LocalSheetHeight.current
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The veil is all the shade there is: the rest of the screen stays as it was.
        HpDialogShade(amount = 0f)
        ThemeBarIcons()
        Box(modifier = Modifier.fillMaxSize().pointerInput(onCancel) { detectTapGestures { onCancel() } }) {
            Veil(sheetHeight = sheetHeight, modifier = Modifier.align(Alignment.BottomCenter))
            Box(
                modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(CARD_MARGIN),
                contentAlignment = Alignment.BottomCenter,
            ) {
                ConfirmSurface(title = title, body = body, modifier = modifier) {
                    CardAnswer(
                        label = confirmLabel,
                        onClick = onConfirm,
                        words = HpColors.PureWhite,
                        ground = Modifier.background(dangerFill(), RoundedCornerShape(CONFIRM_HEIGHT / 2)),
                        modifier = Modifier.heightIn(min = CONFIRM_HEIGHT),
                    )
                    CardAnswer(
                        label = resolvedCancel,
                        onClick = onCancel,
                        words = HpTheme.colors.onSurfaceStrong,
                        ground = Modifier.hpSurface(colors = HpTheme.colors, cornerRadius = CANCEL_HEIGHT / 2),
                        modifier = Modifier.padding(top = HpSpace.S).heightIn(min = CANCEL_HEIGHT),
                    )
                }
            }
        }
    }
}

/**
 * Shades what lies behind the dialog it stands in as deep as today's app does. Android's own shade is
 * far lighter in a light theme.
 */
@Composable
public fun HpDialogShade(amount: Float = HpTheme.colors.scrim.alpha) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(amount) }
}

/** The system's clock and buttons over the card's window keep the colour they had over the app. */
@Composable
private fun ThemeBarIcons() {
    val view = LocalView.current
    val window = (view.parent as? DialogWindowProvider)?.window
    val isLight = !HpTheme.colors.isDark
    SideEffect {
        if (window != null) {
            val bars = WindowCompat.getInsetsController(window, view)
            bars.isAppearanceLightStatusBars = isLight
            bars.isAppearanceLightNavigationBars = isLight
        }
    }
}

@Composable
private fun Veil(sheetHeight: IntState?, modifier: Modifier = Modifier) {
    val veil = if (HpTheme.colors.isDark) DARK_VEIL else LIGHT_VEIL
    val height = if (sheetHeight == null) {
        Modifier.fillMaxHeight()
    } else {
        Modifier.height(with(LocalDensity.current) { sheetHeight.intValue.toDp() })
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(height)
            .background(veil, RoundedCornerShape(topStart = HpRadii.R28, topEnd = HpRadii.R28))
            .testTag("confirm-veil"),
    )
}

@Composable
private fun dangerFill(): Color = if (HpTheme.colors.isDark) DARK_DANGER else HpTheme.colors.destructive

// Reason: an answer is its words, what it does and how it is drawn.
@Suppress("LongParameterList")
@Composable
private fun CardAnswer(label: String, onClick: () -> Unit, words: Color, modifier: Modifier, ground: Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().hpPress(onClick = onClick, pressedScale = 0.97f).then(ground),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(text = label, style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = words))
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
            .hpInsideEdge()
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
        modifier = modifier,
    )
}
