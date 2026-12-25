package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.TonalPill
import com.habitspen.feature.settings.page.settingsCard

private const val PLACEHOLDERS = 3

/** **Recent activity**: the newest few, and the way to all of them. */
@Composable
internal fun ActivitySection(state: ActivityUiState, onEvent: (ActivityEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    SettingsSection(
        title = stringResource(R.string.settings_activity_heading),
        description = stringResource(R.string.settings_activity_line),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(6.dp)) {
            Newest(card = state.card, onRetry = { onEvent(ActivityEvent.Reload) })
        }
        if (state.hasMore && state.card is Fetched.Have) {
            TonalPill(
                label = stringResource(R.string.settings_activity_all),
                onClick = { onEvent(ActivityEvent.ShowAll) },
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** What the card holds: the wait, the reason there is nothing to show, or the events. */
@Composable
private fun Newest(card: Fetched<List<EventRow>>, onRetry: () -> Unit) {
    val colors = HpTheme.colors
    when (card) {
        Fetched.Loading -> PlaceholderRows(count = PLACEHOLDERS)

        is Fetched.Failed -> FetchFailed(
            problem = card,
            offline = stringResource(R.string.settings_activity_offline),
            onRetry = onRetry,
        )

        is Fetched.Have -> if (card.value.isEmpty()) {
            BasicText(
                text = stringResource(R.string.settings_activity_none),
                style = HpType.body(sizeSp = 15f, color = colors.muted),
                modifier = Modifier.padding(12.dp),
            )
        } else {
            card.value.forEachIndexed { index, row ->
                if (index > 0) RowLine(inset = 12.dp)
                ActivityRow(row = row, signFill = colors.raised)
            }
        }
    }
}
