package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.ui.OnNewNumber
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SettingsPageFrame

private val BETWEEN = 26.dp

/** **Privacy & security** of an account: the lock, sign-in emails, devices and Recent activity. */
@Composable
internal fun PrivacyScreen(
    security: SecurityViewModel,
    activity: ActivityViewModel,
    onBack: () -> Unit,
    onToast: (ToastWords) -> Unit,
    modifier: Modifier = Modifier,
    lock: @Composable () -> Unit = {},
) {
    val state by security.state.collectAsStateWithLifecycle()
    val events by activity.state.collectAsStateWithLifecycle()
    // A device signed out is something that happened, so the list of what happened is asked again.
    OnNewNumber(state.changes) { activity.onEvent(ActivityEvent.Reload) }
    state.notice?.let { notice ->
        Said(notice = notice, onToast = onToast, onSaid = { security.onEvent(SecurityEvent.NoticeShown) })
    }
    Box(modifier = modifier) {
        PrivacyContent(
            state = state,
            events = events,
            onSecurity = security::onEvent,
            onActivity = activity::onEvent,
            onBack = onBack,
            lock = lock,
        )
        ActivityOverlay(state = events.sheet, onEvent = activity::onEvent)
    }
}

/** The page itself. */
@Composable
internal fun PrivacyContent(
    state: SecurityUiState,
    events: ActivityUiState,
    onSecurity: (SecurityEvent) -> Unit,
    onActivity: (ActivityEvent) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    lock: @Composable () -> Unit = {},
) {
    SettingsPageFrame(title = stringResource(R.string.settings_privacy), onBack = onBack, modifier = modifier) {
        lock()
        SignInEmailsSection(state = state, onEvent = onSecurity, modifier = Modifier.padding(bottom = BETWEEN))
        DevicesSection(state = state, onEvent = onSecurity, modifier = Modifier.padding(bottom = BETWEEN))
        ActivitySection(state = events, onEvent = onActivity)
    }
}

/** The sheet of all activity. What it showed stays on it while it slides away. */
@Composable
private fun ActivityOverlay(state: ActivitySheetState?, onEvent: (ActivityEvent) -> Unit) {
    var last by remember { mutableStateOf(state) }
    if (state != null) last = state
    val shown = last ?: return
    HpSheet(visible = state != null, onDismiss = { onEvent(ActivityEvent.Close) }, onClosed = { last = null }) {
        ActivitySheet(state = shown, onEvent = onEvent)
    }
}

@Composable
private fun Said(notice: SecurityNotice, onToast: (ToastWords) -> Unit, onSaid: () -> Unit) {
    val words = when (notice) {
        is SecurityNotice.EmailsSet ->
            stringResource(if (notice.isOn) R.string.settings_emails_on else R.string.settings_emails_off)

        is SecurityNotice.DeviceSignedOut -> stringResource(R.string.settings_device_signed_out, notice.name)

        is SecurityNotice.OthersSignedOut ->
            pluralStringResource(
                id = R.plurals.settings_devices_signed_out,
                count = notice.count,
                notice.count,
            )

        is SecurityNotice.Failed -> notice.message
    }
    val say by rememberUpdatedState(onToast)
    LaunchedEffect(notice) {
        say(ToastWords(words))
        onSaid()
    }
}
