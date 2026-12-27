package com.habitspen.feature.settings.guest

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.GuestButtons
import com.habitspen.feature.settings.page.InfoNote
import com.habitspen.feature.settings.page.SectionHeading
import com.habitspen.feature.settings.page.SettingsCard
import com.habitspen.feature.settings.page.SettingsPageFrame
import com.habitspen.feature.settings.page.SettingsSection

/** The **Account** page of a guest (ST-01, GU-07). */
@Composable
internal fun GuestAccountPage(
    onBack: () -> Unit,
    onAccount: (signUp: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    pendingEmail: String? = null,
) {
    SettingsPageFrame(title = stringResource(R.string.settings_account), onBack = onBack, modifier = modifier) {
        Column {
            SectionHeading(stringResource(R.string.settings_guest_name))
            BasicText(
                text = stringResource(R.string.settings_guest_explained),
                style = HpType.body(sizeSp = 14f, color = HpTheme.colors.muted, lineHeightMultiple = 1.45f),
                modifier = Modifier.padding(top = 5.dp, bottom = HpSpace.M),
            )
        }
        SettingsCard(
            title = stringResource(R.string.settings_cloud_title),
            line = pendingEmail?.let { stringResource(R.string.settings_guest_confirm, it) }
                ?: stringResource(R.string.settings_cloud_line),
        ) {
            GuestButtons(
                pendingEmail = pendingEmail,
                onLogIn = { onAccount(false) },
                onCreateAccount = { onAccount(true) },
            )
        }
    }
}

/** **Privacy & security** of a guest: [lock], then why the rest of the page needs an account. */
@Composable
internal fun GuestPrivacyPage(onBack: () -> Unit, modifier: Modifier = Modifier, lock: @Composable () -> Unit = {}) {
    SettingsPageFrame(title = stringResource(R.string.settings_privacy), onBack = onBack, modifier = modifier) {
        lock()
        InfoNote(icon = HpHabitIcons.SHIELD, text = stringResource(R.string.settings_privacy_note))
    }
}

/** **AI & MCP** of a guest: it needs an account. */
@Composable
internal fun GuestAiPage(
    onBack: () -> Unit,
    onAccount: (signUp: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    pendingEmail: String? = null,
) {
    SettingsPageFrame(title = stringResource(R.string.settings_ai), onBack = onBack, modifier = modifier) {
        SettingsSection(
            title = stringResource(R.string.settings_ai_heading),
            description = stringResource(R.string.settings_ai_line),
        ) {
            SettingsCard(title = stringResource(R.string.settings_needs_account), line = null) {
                GuestButtons(
                    pendingEmail = pendingEmail,
                    onLogIn = { onAccount(false) },
                    onCreateAccount = { onAccount(true) },
                )
            }
        }
    }
}
