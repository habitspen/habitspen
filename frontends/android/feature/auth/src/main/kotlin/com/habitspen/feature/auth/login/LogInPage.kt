package com.habitspen.feature.auth.login

import android.content.ContentResolver
import android.content.Context
import android.content.res.Resources
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.core.net.toUri
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.controls.rememberHpToastState
import com.habitspen.feature.auth.R

/**
 * The page a log-in happens on, with what it may turn into: the form, **Check your email.**, and the
 * card that asks before anything changes on the phone.
 */
@Composable
internal fun LogInPage(
    state: LogInUiState,
    onEvent: (LogInEvent) -> Unit,
    onBack: (() -> Unit)?,
    onForgotPassword: () -> Unit,
    web: WebPages,
) {
    val sentTo = state.sentTo
    if (sentTo != null) {
        CheckEmailPage(state = state, address = sentTo, onEvent = onEvent)
    } else {
        LogInScreen(
            state = state,
            onEvent = onEvent,
            links = LogInLinks(
                onBack = onBack,
                onForgotPassword = onForgotPassword,
                onTerms = web.openTerms,
                onPrivacy = web.openPrivacy,
            ),
        )
    }
    // The card is a window of its own, so what it has to say is said inside that window.
    val cardToasts = rememberHpToastState()
    BackupNewsToasts(news = state.backup, toasts = cardToasts)
    val saveBackup = rememberBackupPicker(onEvent)
    state.question?.let { question ->
        val fileName = (question as? Question.Bring)?.fileName.orEmpty()
        QuestionCard(
            question = question,
            onEvent = onEvent,
            onSaveBackup = { saveBackup(fileName) },
            toasts = cardToasts,
        )
    }
}

/** Says once how saving a backup from the question ended, also after the phone was turned. */
@Composable
private fun BackupNewsToasts(news: BackupNews?, toasts: HpToastState) {
    val resources: Resources = LocalResources.current
    var said by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(news) {
        if (news == null || news.number == said) return@LaunchedEffect
        said = news.number
        val words = if (news.isSaved) R.string.auth_backup_saved else R.string.auth_backup_failed
        toasts.show(resources.getString(words))
    }
}

/** Opens Android's window for a new backup file. */
@Composable
private fun rememberBackupPicker(onEvent: (LogInEvent) -> Unit): (fileName: String) -> Unit {
    val context: Context = LocalContext.current.applicationContext
    val send by rememberUpdatedState(onEvent)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) send(LogInEvent.SaveBackup(backupTarget(context.contentResolver, uri.toString())))
    }
    return { fileName -> picker.launch(fileName) }
}

private fun backupTarget(resolver: ContentResolver, address: String): BackupTarget {
    val uri = address.toUri()
    return BackupTarget(
        output = { resolver.openOutputStream(uri, "wt") },
        input = { resolver.openInputStream(uri) },
        delete = { DocumentsContract.deleteDocument(resolver, uri) },
    )
}
