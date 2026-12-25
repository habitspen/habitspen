package com.habitspen.feature.settings.lock

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.HpSwitch
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.settingsCard

private val CIRCLE = 40.dp
private val ICON = 20.dp
private const val ICON_STROKE = 2f

/** The lock's part of **Privacy & security**, with a toast when it didn't work. */
@Composable
internal fun LockSectionScreen(viewModel: LockViewModel, onToast: (ToastWords) -> Unit, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val problem = state.problem
    if (problem != null) {
        val words = stringResource(problem.text)
        val say by rememberUpdatedState(onToast)
        LaunchedEffect(words) {
            say(ToastWords(words))
            viewModel.onEvent(LockEvent.ProblemShown)
        }
    }
    LockSection(state = state, onEvent = viewModel::onEvent, modifier = modifier)
}

/** **Fingerprint lock** and its switch (stage-d.md §4.7). */
@Composable
internal fun LockSection(state: LockUiState, onEvent: (LockEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val name = stringResource(R.string.settings_lock_switch)
    SettingsSection(
        title = stringResource(R.string.settings_lock_heading),
        description = stringResource(R.string.settings_lock_line),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .settingsCard(colors)
                .padding(start = 12.dp, top = 10.dp, end = 6.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(CIRCLE)
                    .background(color = colors.raised, shape = CircleShape)
                    .border(width = 1.dp, color = colors.hairBorder, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                HpIcon(icon = HpUiIcons.FINGER, size = ICON, tint = colors.ink, strokeWidth = ICON_STROKE)
            }
            Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                BasicText(text = name, style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink))
                BasicText(
                    text = stringResource(R.string.settings_lock_fallback),
                    style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.35f),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            HpSwitch(
                checked = state.isOn,
                onCheckedChange = { onEvent(LockEvent.Turn(it)) },
                enabled = !state.isAsking,
                contentDescription = name,
            )
        }
    }
}
