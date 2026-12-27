package com.habitspen.feature.settings.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.InfoNote
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.settingsCard
import com.habitspen.feature.settings.privacy.Fetched

private val LOADING_HEIGHT = 140.dp
private val BUTTON = 48.dp
private const val FULL = 0.45f

/** **Connected apps & keys**: how many, **New access key**, and a card for each (ST-07). */
@Composable
internal fun ConnectionsSection(
    state: AiUiState,
    onEvent: (AiEvent) -> Unit,
    onNewKey: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = (state.connections as? Fetched.Have)?.value
    SettingsSection(
        title = stringResource(R.string.settings_ai_connected),
        description = stringResource(R.string.settings_ai_connected_line),
        modifier = modifier,
    ) {
        Header(
            count = rows?.size ?: 0,
            limit = state.limit,
            isFull = rows != null && rows.size >= state.limit,
            onNewKey = onNewKey,
            modifier = Modifier.padding(bottom = HpSpace.M),
        )
        Connections(state = state, onEvent = onEvent)
    }
}

// Reason: FlowRow lets the pieces wrap at large text, and is still marked experimental.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(count: Int, limit: Int, isFull: Boolean, onNewKey: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(24.dp)
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(
            text = stringResource(R.string.settings_ai_active, count, limit),
            style = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted),
        )
        Row(
            modifier = Modifier
                .alpha(if (isFull) FULL else 1f)
                .hpPress(onClick = onNewKey, enabled = !isFull, pressedScale = 0.96f)
                .background(color = colors.reverse, shape = shape)
                .border(
                    width = 1.dp,
                    color = if (colors.isGlass) colors.raisedBorder else colors.reverse,
                    shape = shape,
                )
                .heightIn(min = BUTTON)
                .hpInsideEdge()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            HpIcon(icon = HpUiIcons.PLUS, size = 18.dp, tint = colors.reverseInk)
            BasicText(
                text = stringResource(R.string.settings_ai_new_key),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.reverseInk),
            )
        }
    }
}

@Composable
private fun Connections(state: AiUiState, onEvent: (AiEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    when (val connections = state.connections) {
        Fetched.Loading -> Box(modifier.fillMaxWidth().height(LOADING_HEIGHT).settingsCard(colors))

        is Fetched.Failed -> Column(modifier = modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
            BasicText(
                text = if (connections.isOffline) {
                    stringResource(R.string.settings_ai_offline)
                } else {
                    connections.message
                },
                style = HpType.body(
                    sizeSp = 14f,
                    weight = FontWeight.SemiBold,
                    color = colors.destructive,
                    lineHeightMultiple = 1.4f,
                ),
            )
            OutlinePill(
                label = stringResource(R.string.settings_try_again),
                icon = null,
                onClick = { onEvent(AiEvent.Retry) },
                enabled = !state.isLoading,
                modifier = Modifier.padding(top = 10.dp),
            )
        }

        is Fetched.Have -> if (connections.value.isEmpty()) {
            InfoNote(icon = HpUiIcons.AI, text = stringResource(R.string.settings_ai_none), modifier = modifier)
        } else {
            Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(HpSpace.M)) {
                connections.value.forEach { row -> key(row.id) { ConnectionCard(row = row, onEvent = onEvent) } }
            }
        }
    }
}

// Reason: FlowRow lets the pieces wrap at large text, and is still marked experimental.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionCard(row: ConnectionRow, onEvent: (AiEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val lastUsed = row.lastUsedAgo?.let { stringResource(R.string.settings_ai_last_used, it) }
        ?: stringResource(R.string.settings_ai_never_used)
    Column(modifier = modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            BasicText(
                text = row.name,
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink).forName(row.name),
            )
            Chip(text = stringResource(if (row.isApp) R.string.settings_ai_app else R.string.settings_ai_key))
        }
        BasicText(
            text = stringResource(R.string.settings_ai_card_line, row.keyStart, row.created, lastUsed),
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            modifier = Modifier.padding(top = 6.dp),
        )
        OutlinePill(
            label = stringResource(R.string.settings_ai_revoke),
            icon = null,
            destructive = true,
            onClick = { onEvent(AiEvent.AskRevoke(row.id)) },
            modifier = Modifier.padding(top = 12.dp),
        )
        Box(Modifier.padding(top = 14.dp, bottom = 12.dp).fillMaxWidth().height(1.dp).background(colors.line))
        PermissionsList(rights = row.rights, onTurn = { right, on -> onEvent(AiEvent.Turn(row.id, right, on)) })
    }
}
