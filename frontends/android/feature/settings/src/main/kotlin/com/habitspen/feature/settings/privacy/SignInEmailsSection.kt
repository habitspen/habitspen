package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.TonalPill
import com.habitspen.feature.settings.page.settingsCard

/** **New sign-in emails** and its switch, kept on the server for the account. */
@Composable
internal fun SignInEmailsSection(
    state: SecurityUiState,
    onEvent: (SecurityEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = HpTheme.colors
    val name = stringResource(R.string.settings_emails_switch)
    val note = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.45f)
    SettingsSection(
        title = stringResource(R.string.settings_emails_heading),
        description = stringResource(R.string.settings_emails_line),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .settingsCard(colors)
                .padding(start = 16.dp, top = 10.dp, end = 6.dp, bottom = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    text = name,
                    style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink),
                    modifier = Modifier.weight(1f),
                )
                HpSwitch(
                    checked = state.signInEmails == true,
                    onCheckedChange = { onEvent(SecurityEvent.SetEmails(it)) },
                    enabled = state.signInEmails != null && !state.isEmailsBusy,
                    contentDescription = name,
                )
            }
            Row(
                modifier = Modifier.padding(top = 6.dp, end = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.signInEmails == null) {
                    BasicText(
                        text = stringResource(R.string.settings_emails_offline),
                        style = note,
                        modifier = Modifier.weight(1f),
                    )
                    TonalPill(
                        label = stringResource(R.string.settings_try_again),
                        onClick = { onEvent(SecurityEvent.RetryEmails) },
                        enabled = !state.isEmailsBusy,
                    )
                } else {
                    BasicText(text = stringResource(R.string.settings_emails_note), style = note)
                }
            }
        }
    }
}
