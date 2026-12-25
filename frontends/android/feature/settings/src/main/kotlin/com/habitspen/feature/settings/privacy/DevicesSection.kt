package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.limits.MAX_DEVICES
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.settingsCard

private const val PLACEHOLDERS = 2
private val BUTTON = 48.dp

/** **Signed-in devices**, this phone first, each other one with its **Sign out** (ST-05). */
@Composable
internal fun DevicesSection(state: SecurityUiState, onEvent: (SecurityEvent) -> Unit, modifier: Modifier = Modifier) {
    val rows = (state.devices as? Fetched.Have)?.value
    val title = if (rows == null) {
        stringResource(R.string.settings_devices_heading)
    } else {
        stringResource(R.string.settings_devices_count, rows.size, MAX_DEVICES)
    }
    SettingsSection(
        title = title,
        description = stringResource(R.string.settings_devices_line, MAX_DEVICES),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(HpTheme.colors).padding(6.dp)) {
            when (val devices = state.devices) {
                Fetched.Loading -> PlaceholderRows(count = PLACEHOLDERS)

                is Fetched.Failed -> FetchFailed(
                    problem = devices,
                    offline = stringResource(R.string.settings_devices_offline),
                    onRetry = { onEvent(SecurityEvent.RetryDevices) },
                    isBusy = state.isDevicesBusy,
                )

                is Fetched.Have -> devices.value.forEachIndexed { index, device ->
                    if (index > 0) RowLine(inset = 12.dp)
                    Device(row = device, isBusy = state.isDevicesBusy, onEvent = onEvent)
                }
            }
        }
        if (rows.orEmpty().any { !it.isThisOne }) {
            OutlinePill(
                label = stringResource(R.string.settings_devices_sign_out_others),
                icon = null,
                onClick = { onEvent(SecurityEvent.SignOutOthers) },
                enabled = !state.isDevicesBusy,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun Device(row: DeviceRow, isBusy: Boolean, onEvent: (SecurityEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowSign(
            icon = if (row.isPhone) HpHabitIcons.PHONE else HpHabitIcons.LAPTOP,
            fill = if (row.isThisOne) colors.reverse else colors.raised,
            tint = if (row.isThisOne) colors.accent else colors.ink,
            size = 20.dp,
        )
        val thisOne = stringResource(R.string.settings_device_this)
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            BasicText(
                text = buildAnnotatedString {
                    append(row.name)
                    if (row.isThisOne) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = colors.accentText)) {
                            append(thisOne)
                        }
                    }
                },
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink).forName(row.name),
            )
            BasicText(
                text = stringResource(R.string.settings_device_active, row.activeAgo),
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (!row.isThisOne) {
            val spoken = stringResource(R.string.settings_device_sign_out, row.name)
            Box(
                modifier = Modifier
                    .hpPress(
                        onClick = { onEvent(SecurityEvent.SignOutDevice(row.id)) },
                        enabled = !isBusy,
                        pressedScale = 0.96f,
                    )
                    .semantics { contentDescription = spoken }
                    .heightIn(min = BUTTON)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    text = stringResource(R.string.settings_sign_out),
                    style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.ink),
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
        }
    }
}
