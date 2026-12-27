package com.habitspen.feature.settings.privacy

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.SheetButton

private const val TALL = 0.92f
private const val PLACEHOLDERS = 4
private val OLDER_HEIGHT = 48.dp

/** All of the last 90 days, newest first, fifty at a time. */
@Composable
internal fun ActivitySheet(state: ActivitySheetState, onEvent: (ActivityEvent) -> Unit, modifier: Modifier = Modifier) {
    HpTallSheet(share = TALL, modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize()) {
            Header(onClose = { onEvent(ActivityEvent.Close) })
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 24.dp),
            ) {
                itemsIndexed(items = state.rows, key = { _, row -> row.id }) { index, row ->
                    Column {
                        if (index > 0) RowLine(inset = 10.dp)
                        ActivityRow(row = row, signFill = HpTheme.colors.card)
                    }
                }
                item(key = "after") { AfterRows(state = state, onEvent = onEvent) }
                item(key = "done") {
                    SheetButton(
                        label = stringResource(R.string.settings_activity_done),
                        onClick = { onEvent(ActivityEvent.Close) },
                        modifier = Modifier.padding(start = 8.dp, top = 10.dp, end = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Header(onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, top = 14.dp, end = 16.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = stringResource(R.string.settings_activity_heading),
            style = HpType.display(sizeSp = 26f, color = HpTheme.colors.ink, letterSpacingSp = -0.6f),
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        HpCircleButton(
            icon = HpUiIcons.CLOSE,
            iconSize = 18.dp,
            contentDescription = stringResource(R.string.settings_close),
            onClick = onClose,
        )
    }
}

/** What stands under the rows: the reason it stopped, the wait, or the way to older ones. */
@Composable
private fun AfterRows(state: ActivitySheetState, onEvent: (ActivityEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val problem = state.problem
    when {
        problem != null -> FetchFailed(
            problem = problem,
            offline = stringResource(R.string.settings_activity_offline),
            onRetry = { onEvent(ActivityEvent.ShowOlder) },
            modifier = modifier,
            isBusy = state.isBusy,
        )

        state.isBusy && state.rows.isEmpty() -> PlaceholderRows(count = PLACEHOLDERS, modifier = modifier)

        state.rows.isEmpty() -> BasicText(
            text = stringResource(R.string.settings_activity_none),
            style = HpType.body(sizeSp = 15f, color = colors.muted),
            modifier = modifier.padding(16.dp),
        )

        state.hasMore -> Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = 6.dp)
                .hpPress(
                    onClick = { onEvent(ActivityEvent.ShowOlder) },
                    enabled = !state.isBusy,
                    pressedScale = 0.97f,
                )
                .height(OLDER_HEIGHT),
            contentAlignment = Alignment.Center,
        ) {
            val words = if (state.isBusy) R.string.settings_activity_loading else R.string.settings_activity_older
            BasicText(
                text = stringResource(words),
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.muted),
            )
        }
    }
}
