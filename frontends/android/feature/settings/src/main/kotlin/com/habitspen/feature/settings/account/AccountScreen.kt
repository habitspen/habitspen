package com.habitspen.feature.settings.account

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.FormSheet

/** The Account page with its sheets and its sign-out card. */
@Composable
internal fun AccountScreen(
    viewModel: AccountViewModel,
    sheets: AccountSheetViewModel,
    onBack: () -> Unit,
    onToast: (ToastWords) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val sheet by sheets.state.collectAsStateWithLifecycle()
    Notices(
        isNameSaved = state.isNameSaved,
        isPasswordChanged = sheet.isPasswordChanged,
        onToast = onToast,
        onNameSaid = { viewModel.onEvent(AccountEvent.NoticeShown) },
        onPasswordSaid = { sheets.onEvent(AccountSheetEvent.NoticeShown) },
    )
    Box(modifier = modifier) {
        AccountContent(
            state = state,
            onEvent = viewModel::onEvent,
            onSheet = { sheets.onEvent(AccountSheetEvent.Open(it)) },
            onBack = onBack,
        )
        FormSheet(
            form = sheet.form,
            isBusy = sheet.form?.isBusy == true,
            onDismiss = { sheets.onEvent(AccountSheetEvent.Close) },
        ) { form ->
            AccountFormContent(form = form, onEvent = sheets::onEvent)
        }
    }
    state.signOut?.let { SignOutCard(question = it, onEvent = viewModel::onEvent) }
}

// Reason: two things to say, each with its own way of saying it was said.
@Suppress("LongParameterList")
@Composable
private fun Notices(
    isNameSaved: Boolean,
    isPasswordChanged: Boolean,
    onToast: (ToastWords) -> Unit,
    onNameSaid: () -> Unit,
    onPasswordSaid: () -> Unit,
) {
    val nameSaved = stringResource(R.string.settings_name_saved)
    val passwordChanged = stringResource(R.string.settings_password_changed)
    val say by rememberUpdatedState(onToast)
    val focus = LocalFocusManager.current
    LaunchedEffect(isNameSaved) {
        if (!isNameSaved) return@LaunchedEffect
        // The keyboard goes once the name is saved, or it would cover the words saying so.
        focus.clearFocus()
        say(ToastWords(nameSaved))
        onNameSaid()
    }
    LaunchedEffect(isPasswordChanged) {
        if (!isPasswordChanged) return@LaunchedEffect
        say(ToastWords(passwordChanged))
        onPasswordSaid()
    }
}
