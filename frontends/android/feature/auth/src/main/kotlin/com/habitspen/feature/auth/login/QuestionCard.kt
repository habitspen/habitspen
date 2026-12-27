package com.habitspen.feature.auth.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.habitspen.core.designsystem.controls.HpDialogShade
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.LocalHpCovered
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpShadows
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.feature.auth.R

private val CARD_CORNERS = 28.dp
private val CARD_WIDEST = 420.dp
private val BUTTON_HEIGHT = 56.dp
private val PLAIN_HEIGHT = 48.dp

private enum class Look { MAIN, OUTLINE, DANGER, PLAIN }

private class Answer(val text: String, val look: Look, val isDownload: Boolean = false, val onClick: () -> Unit)

/**
 * The card a log-in stops at (`guest_login_sheet.dart`): what becomes of a guest's data, or of a
 * move that was never finished. It can't be closed while it works; closing it is **Cancel**.
 */
@Composable
internal fun QuestionCard(
    question: Question,
    onEvent: (LogInEvent) -> Unit,
    onSaveBackup: () -> Unit,
    toasts: HpToastState,
) {
    QuestionWords(question, onEvent, onSaveBackup) { words -> InWindow(words = words, toasts = toasts) }
}

/** What the card for [question] says and offers, put wherever [place] puts it. */
@Composable
internal fun QuestionWords(
    question: Question,
    onEvent: (LogInEvent) -> Unit,
    onSaveBackup: () -> Unit,
    place: @Composable (CardWords) -> Unit,
) {
    when (question) {
        is Question.Bring -> if (question.isRemoving) {
            RemoveData(question, onEvent, onSaveBackup, place)
        } else {
            BringData(question, onEvent, place)
        }

        is Question.Unfinished -> Unfinished(question, onEvent, place)
    }
}

@Composable
private fun BringData(question: Question.Bring, onEvent: (LogInEvent) -> Unit, place: @Composable (CardWords) -> Unit) {
    place(
        CardWords(
            title = stringResource(R.string.auth_bring_title),
            body = stringResource(R.string.auth_bring_body, question.summary, question.email),
            problem = question.problem,
            isBusy = question.isBusy,
            onClose = { onEvent(LogInEvent.CancelQuestion) },
        ) {
            val add = if (question.isBusy) R.string.auth_bring_checking else R.string.auth_bring_add
            CardButtons(
                isBusy = question.isBusy,
                first = Answer(stringResource(add), Look.MAIN) { onEvent(LogInEvent.AddPhoneData) },
                second = Answer(
                    stringResource(R.string.auth_bring_only_account),
                    Look.OUTLINE,
                ) { onEvent(LogInEvent.AskToRemove) },
                last = Answer(stringResource(R.string.auth_cancel), Look.PLAIN) { onEvent(LogInEvent.CancelQuestion) },
            )
        },
    )
}

@Composable
private fun RemoveData(
    question: Question.Bring,
    onEvent: (LogInEvent) -> Unit,
    onSaveBackup: () -> Unit,
    place: @Composable (CardWords) -> Unit,
) {
    place(
        CardWords(
            title = stringResource(R.string.auth_remove_title),
            body = stringResource(R.string.auth_remove_body, question.summary, question.email),
            problem = question.problem,
            isBusy = question.isBusy,
            onClose = { onEvent(LogInEvent.CancelQuestion) },
        ) {
            val remove = if (question.isBusy) R.string.auth_remove_logging_in else R.string.auth_remove_confirm
            CardButtons(
                isBusy = question.isBusy,
                first = Answer(
                    stringResource(R.string.auth_remove_save),
                    Look.OUTLINE,
                    isDownload = true,
                    onClick = onSaveBackup,
                ),
                second = Answer(stringResource(remove), Look.DANGER) { onEvent(LogInEvent.RemoveAndLogIn) },
                last = Answer(stringResource(R.string.auth_back), Look.PLAIN) { onEvent(LogInEvent.BackInQuestion) },
            )
        },
    )
}

@Composable
private fun Unfinished(
    question: Question.Unfinished,
    onEvent: (LogInEvent) -> Unit,
    place: @Composable (CardWords) -> Unit,
) {
    place(
        CardWords(
            title = null,
            body = stringResource(R.string.auth_unfinished_body, question.email),
            problem = null,
            isBusy = question.isBusy,
            onClose = { onEvent(LogInEvent.CancelQuestion) },
        ) {
            CardButtons(
                isBusy = question.isBusy,
                first = Answer(stringResource(R.string.auth_unfinished_log_in, question.email), Look.MAIN) {
                    onEvent(LogInEvent.LogInToFinish)
                },
                second = Answer(stringResource(R.string.auth_unfinished_delete), Look.DANGER) {
                    onEvent(LogInEvent.DeleteUnfinished)
                },
                last = Answer(stringResource(R.string.auth_cancel), Look.PLAIN) { onEvent(LogInEvent.CancelQuestion) },
            )
        },
    )
}

/** Everything a card holds. */
internal class CardWords(
    val title: String?,
    val body: String,
    val problem: String?,
    val isBusy: Boolean,
    val onClose: () -> Unit,
    val buttons: @Composable ColumnScope.() -> Unit,
)

@Composable
private fun InWindow(words: CardWords, toasts: HpToastState) {
    // A dialog is a window of its own, above the whole app and so above the lock too.
    if (LocalHpCovered.current) return
    Dialog(
        onDismissRequest = { if (!words.isBusy) words.onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        HpDialogShade()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(words.isBusy) { detectTapGestures { if (!words.isBusy) words.onClose() } }
                .systemBarsPadding()
                .padding(18.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            CardSurface(words)
        }
        HpToastHost(state = toasts, hasBottomBar = false)
    }
}

@Composable
internal fun CardSurface(words: CardWords) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CARD_CORNERS)
    Column(
        modifier = Modifier
            .widthIn(max = CARD_WIDEST)
            .fillMaxWidth()
            .semantics { paneTitle = words.title ?: words.body }
            .pointerInput(Unit) { detectTapGestures {} }
            .hpShadows(shadows = colors.raisedShadows, shape = shape)
            .background(color = colors.sheetBackground, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .hpTopHighlight(color = colors.hairTopHighlight, cornerRadius = CARD_CORNERS)
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, top = 22.dp, end = 20.dp, bottom = 16.dp),
    ) {
        if (words.title != null) {
            BasicText(
                text = words.title,
                style = HpType.display(sizeSp = 22f, color = colors.ink, letterSpacingSp = -0.4f),
            )
            Spacer(modifier = Modifier.height(10.dp))
        }
        BasicText(text = words.body, style = HpType.body(color = colors.muted, lineHeightMultiple = 1.45f))
        if (words.problem != null) {
            Spacer(modifier = Modifier.height(12.dp))
            BasicText(
                text = words.problem,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.destructive,
                    lineHeightMultiple = 1.4f,
                ),
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        words.buttons(this)
    }
}

@Composable
private fun CardButtons(isBusy: Boolean, first: Answer, second: Answer, last: Answer) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CardButton(first, enabled = !isBusy)
        CardButton(second, enabled = !isBusy)
        CardButton(last, enabled = !isBusy)
    }
}

private fun Modifier.ground(look: Look, colors: HpColors, shape: Shape): Modifier = when (look) {
    Look.MAIN -> {
        val edge = if (colors.isGlass) colors.raisedBorder else Color.Transparent
        background(color = colors.reverse, shape = shape).border(width = 1.dp, color = edge, shape = shape)
    }

    Look.DANGER -> background(color = colors.destructive, shape = shape)

    Look.OUTLINE ->
        background(color = colors.raised, shape = shape)
            .border(width = 1.5.dp, color = colors.lineStrong, shape = shape)

    Look.PLAIN -> this
}

@Composable
private fun CardButton(answer: Answer, enabled: Boolean) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(CARD_CORNERS)
    val ink = when (answer.look) {
        Look.MAIN -> colors.reverseInk

        // The words on red are the page's own colour, dark on a dark theme and white on the light one.
        Look.DANGER -> if (colors.isDark) colors.background else colors.card

        Look.OUTLINE, Look.PLAIN -> colors.ink
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = answer.onClick, enabled = enabled, pressedScale = 0.97f)
            .ground(look = answer.look, colors = colors, shape = shape)
            .heightIn(min = if (answer.look == Look.PLAIN) PLAIN_HEIGHT else BUTTON_HEIGHT)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (answer.isDownload) {
            HpIcon(HpUiIcons.DOWNLOAD, size = 18.dp, tint = ink)
            Spacer(modifier = Modifier.width(8.dp))
        }
        BasicText(
            text = answer.text,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = ink, textAlign = TextAlign.Center),
        )
    }
}
