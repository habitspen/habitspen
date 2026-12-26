package com.habitspen.feature.settings.index

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.model.trimWhiteSpace
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.navigation.SettingsPage
import com.habitspen.feature.settings.page.AvatarCircle
import com.habitspen.feature.settings.page.GuestButtons
import com.habitspen.feature.settings.page.Initial
import com.habitspen.feature.settings.page.isLargeText
import com.habitspen.feature.settings.page.settingsCard

private val ROW_HEIGHT = 56.dp
private const val TITLE_SHARE = 0.62f

/**
 * The Settings tab (ST-01, GU-06): the profile card, for a guest with **Log in** and
 * **Create account**, and one card of seven rows. [version] is shown beside **About**, *Locked*
 * beside **Privacy & security** while the lock is on, and [index] says whose phone it is.
 */
// Reason: the tab's words, its two ways out and the space under it are one screen's contract.
@Suppress("LongParameterList")
@Composable
internal fun SettingsIndex(
    version: String,
    onOpen: (SettingsPage) -> Unit,
    onAccount: (signUp: Boolean) -> Unit,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    isLocked: Boolean = false,
    index: IndexUiState = IndexUiState(),
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = HpSpace.TAB_PADDING, end = HpSpace.TAB_PADDING, top = HpSpace.TAB_TOP_PADDING)
            .padding(bottom = bottomInset + HpSpace.XL),
    ) {
        HpTabHeader(title = { HpPageTitle(title = stringResource(R.string.settings_title)) })
        Spacer(Modifier.height(11.dp))
        val account = index.account
        if (account != null) {
            AccountProfile(account = account, onOpen = { onOpen(SettingsPage.ACCOUNT) })
        } else {
            GuestProfile(
                pendingEmail = index.pendingEmail,
                onOpen = { onOpen(SettingsPage.ACCOUNT) },
                onAccount = onAccount,
            )
        }
        Spacer(Modifier.height(HpSpace.L))
        Rows(version = version, isLocked = isLocked, sync = index.sync.takeIf { account != null }, onOpen = onOpen)
    }
}

@Composable
private fun GuestProfile(pendingEmail: String?, onOpen: () -> Unit, onAccount: (signUp: Boolean) -> Unit) {
    val colors = HpTheme.colors
    val name = stringResource(R.string.settings_guest_name)
    val line = pendingEmail?.let { stringResource(R.string.settings_guest_waiting, it) }
        ?: stringResource(R.string.settings_guest_line)
    Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(18.dp)) {
        ProfileRow(name = name, line = line, onOpen = onOpen) {
            HpIcon(icon = HpHabitIcons.PHONE, size = 22.dp, tint = HpColors.PureWhite, strokeWidth = 2.1f)
        }
        GuestButtons(
            pendingEmail = pendingEmail,
            onLogIn = { onAccount(false) },
            onCreateAccount = { onAccount(true) },
            modifier = Modifier.padding(top = HpSpace.L),
        )
    }
}

/** An account's card: the name, or else the address, and the whole of it opens the page. */
@Composable
private fun AccountProfile(account: IndexAccount, onOpen: () -> Unit) {
    val colors = HpTheme.colors
    val shown = account.name.trimWhiteSpace().ifEmpty { account.email }
    Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(18.dp)) {
        ProfileRow(name = shown, line = account.email, onOpen = onOpen) { Initial(shown) }
    }
}

/** The circle with [mark] in it, two lines and the arrow that says it opens something. */
@Composable
private fun ProfileRow(name: String, line: String, onOpen: () -> Unit, mark: @Composable () -> Unit) {
    val colors = HpTheme.colors
    val spoken = stringResource(R.string.settings_account_spoken, name, line)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = onOpen, pressedScale = 0.98f)
            .semantics(mergeDescendants = true) { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AvatarCircle(mark = mark)
        Column(modifier = Modifier.weight(1f).padding(start = 14.dp, end = HpSpace.S)) {
            BasicText(
                text = name,
                maxLines = if (isLargeText()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 18f, weight = FontWeight.Bold, color = colors.ink).forName(name),
            )
            BasicText(
                text = line,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        HpIcon(icon = HpUiIcons.CR, size = 18.dp, tint = colors.offSurface)
    }
}

@Composable
private fun Rows(version: String, isLocked: Boolean, sync: SyncValue?, onOpen: (SettingsPage) -> Unit) {
    val colors = HpTheme.colors
    Column(modifier = Modifier.fillMaxWidth().settingsCard(colors)) {
        SettingsRow(R.string.settings_account, value = null, onClick = { onOpen(SettingsPage.ACCOUNT) })
        RowLine()
        SettingsRow(R.string.settings_appearance, value = null, onClick = { onOpen(SettingsPage.APPEARANCE) })
        RowLine()
        SettingsRow(R.string.settings_notifications, value = null, onClick = { onOpen(SettingsPage.NOTIFICATIONS) })
        RowLine()
        SettingsRow(
            title = R.string.settings_privacy,
            value = if (isLocked) stringResource(R.string.settings_value_locked) else null,
            onClick = { onOpen(SettingsPage.PRIVACY) },
        )
        RowLine()
        SettingsRow(
            title = R.string.settings_data,
            value = sync?.let { syncValueText(it) } ?: stringResource(R.string.settings_value_backup),
            isWarning = sync?.isWarning == true,
            onClick = { onOpen(SettingsPage.DATA) },
        )
        RowLine()
        SettingsRow(
            title = R.string.settings_ai,
            value = stringResource(
                if (sync != null) R.string.settings_value_enabled else R.string.settings_value_needs_account,
            ),
            onClick = { onOpen(SettingsPage.AI) },
        )
        RowLine()
        SettingsRow(R.string.settings_about, value = version, onClick = { onOpen(SettingsPage.ABOUT) })
    }
}

@Composable
private fun RowLine() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .height(1.dp)
            .background(HpTheme.colors.line),
    )
}

@Composable
private fun syncValueText(value: SyncValue): String = when (value) {
    SyncValue.UpdateRequired -> stringResource(R.string.settings_value_update_required)
    SyncValue.Downloading -> stringResource(R.string.settings_value_downloading)
    SyncValue.Syncing -> stringResource(R.string.settings_value_syncing)
    SyncValue.Offline -> stringResource(R.string.settings_value_offline)
    is SyncValue.Waiting -> stringResource(R.string.settings_value_pending, "${value.changes}")
    SyncValue.UpToDate -> stringResource(R.string.settings_value_up_to_date)
}

/** One row: its name, and its value beside it, or under it when the text is large. */
@Composable
private fun SettingsRow(title: Int, value: String?, onClick: () -> Unit, isWarning: Boolean = false) {
    val colors = HpTheme.colors
    val isStacked = isLargeText()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = 0.98f)
            .heightIn(min = ROW_HEIGHT)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = stringResource(title)
        if (isStacked) {
            Column(modifier = Modifier.weight(1f)) {
                RowName(name, maxLines = Int.MAX_VALUE)
                if (value != null) RowValue(value, isWarning, maxLines = 2, modifier = Modifier.padding(top = 2.dp))
            }
        } else {
            NameAndValue(name, value, isWarning, modifier = Modifier.weight(1f))
        }
        HpIcon(icon = HpUiIcons.CR, size = 18.dp, tint = colors.offSurface, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun NameAndValue(name: String, value: String?, isWarning: Boolean, modifier: Modifier = Modifier) {
    if (value == null) {
        Box(modifier = modifier) { RowName(name, maxLines = 1) }
        return
    }
    // The name takes what it needs up to its share; the value has the rest and ends the line.
    BoxWithConstraints(modifier = modifier) {
        val widest = maxWidth * TITLE_SHARE
        Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.M)) {
            RowName(name, maxLines = 1, modifier = Modifier.widthIn(max = widest))
            RowValue(value, isWarning, maxLines = 1, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
        }
    }
}

@Composable
private fun RowName(name: String, maxLines: Int, modifier: Modifier = Modifier) {
    BasicText(
        text = name,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = HpType.body(sizeSp = 16f, weight = FontWeight.SemiBold, color = HpTheme.colors.ink),
    )
}

// Reason: one value's words, colour and place.
@Suppress("LongParameterList")
@Composable
private fun RowValue(
    value: String,
    isWarning: Boolean,
    maxLines: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Start,
) {
    val colors = HpTheme.colors
    BasicText(
        text = value,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = HpType.body(
            weight = if (isWarning) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isWarning) colors.destructive else colors.muted,
            textAlign = textAlign,
        ),
    )
}
