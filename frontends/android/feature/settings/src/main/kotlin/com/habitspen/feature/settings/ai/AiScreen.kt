package com.habitspen.feature.settings.ai

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.ConfirmAnswer
import com.habitspen.feature.settings.page.ConfirmCard
import com.habitspen.feature.settings.page.SettingsPageFrame

private val BETWEEN = 26.dp

/** What the page tells the rest of the app. */
internal class AiLinks(
    val onBack: () -> Unit,
    val onToast: (ToastWords) -> Unit,
    /** True while the sheet of a new key is open: it stays out of the recent apps (C45). */
    val onSecretShown: (Boolean) -> Unit,
)

/** **AI & MCP** of an account (ST-07). */
@Composable
internal fun AiScreen(ai: AiViewModel, newKey: NewKeyViewModel, links: AiLinks, modifier: Modifier = Modifier) {
    val state by ai.state.collectAsStateWithLifecycle()
    val sheet by newKey.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val say by rememberUpdatedState(links.onToast)
    val urlCopied = stringResource(R.string.settings_ai_url_copied)
    val keyCopied = stringResource(R.string.settings_ai_key_copied)
    state.notice?.let { notice -> Said(notice, links.onToast) { ai.onEvent(AiEvent.NoticeShown) } }
    val made = sheet.form?.made
    LaunchedEffect(made?.connection?.id) {
        if (made != null) ai.onEvent(AiEvent.Made(made.connection))
    }
    if (sheet.form != null) SecretShown(links.onSecretShown)
    Box(modifier = modifier) {
        AiContent(
            state = state,
            onEvent = ai::onEvent,
            onNewKey = { newKey.onEvent(NewKeyEvent.Open) },
            onCopyUrl = {
                context.copy(state.serverUrl)
                say(ToastWords(urlCopied))
            },
            onBack = links.onBack,
        )
        KeyOverlay(
            form = sheet.form,
            onEvent = newKey::onEvent,
            onCopy = {
                context.copy(it, isSecret = true)
                say(ToastWords(keyCopied))
            },
        )
    }
    state.asking?.let { RevokeCard(row = it, onEvent = ai::onEvent) }
}

/** The page itself. */
@Composable
internal fun AiContent(
    state: AiUiState,
    onEvent: (AiEvent) -> Unit,
    onNewKey: () -> Unit,
    onCopyUrl: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingsPageFrame(title = stringResource(R.string.settings_ai), onBack = onBack, modifier = modifier) {
        ServerSection(url = state.serverUrl, onCopy = onCopyUrl, modifier = Modifier.padding(bottom = BETWEEN))
        SetupSection(url = state.serverUrl, modifier = Modifier.padding(bottom = BETWEEN))
        ConnectionsSection(state = state, onEvent = onEvent, onNewKey = onNewKey)
    }
}

@Composable
internal fun RevokeCard(row: ConnectionRow, onEvent: (AiEvent) -> Unit) {
    ConfirmCard(
        title = stringResource(R.string.settings_ai_revoke_title, row.name),
        body = AnnotatedString(stringResource(R.string.settings_ai_revoke_line)),
        answer = ConfirmAnswer(
            label = stringResource(R.string.settings_ai_revoke_yes),
            isDestructive = true,
            isCancelQuiet = true,
        ),
        cancel = stringResource(R.string.settings_ai_cancel),
        onConfirm = { onEvent(AiEvent.Revoke) },
        onCancel = { onEvent(AiEvent.Keep) },
    )
}

/** Says that a secret is on the screen for as long as this is drawn. */
@Composable
private fun SecretShown(onSecretShown: (Boolean) -> Unit) {
    val tell by rememberUpdatedState(onSecretShown)
    DisposableEffect(Unit) {
        tell(true)
        onDispose { tell(false) }
    }
}

/** The sheet. What it showed stays on it while it slides away, then it is let go. */
@Composable
private fun KeyOverlay(form: NewKeyForm?, onEvent: (NewKeyEvent) -> Unit, onCopy: (String) -> Unit) {
    var last by remember { mutableStateOf(form) }
    if (form != null) last = form
    val shown = last ?: return
    HpSheet(
        visible = form != null,
        onDismiss = { onEvent(NewKeyEvent.Close) },
        canClose = !shown.isBusy,
        onClosed = { last = null },
    ) {
        NewKeySheet(form = shown, onEvent = onEvent, onCopy = onCopy)
    }
}

@Composable
private fun Said(notice: AiNotice, onToast: (ToastWords) -> Unit, onSaid: () -> Unit) {
    val words = when (notice) {
        AiNotice.PermissionsSaved -> stringResource(R.string.settings_ai_saved)
        is AiNotice.Revoked -> stringResource(R.string.settings_ai_revoked, notice.name)
        is AiNotice.Failed -> notice.message
    }
    val say by rememberUpdatedState(onToast)
    LaunchedEffect(notice) {
        say(ToastWords(words))
        onSaid()
    }
}
