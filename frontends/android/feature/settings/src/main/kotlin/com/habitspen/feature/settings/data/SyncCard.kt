package com.habitspen.feature.settings.data

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpSpinner
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.groupDigits
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.page.TonalPill
import com.habitspen.feature.settings.page.settingsCard

/** How the sync is doing, with **Sync now** (`_SyncCard`). */
@Composable
internal fun SyncCard(state: SyncCardState, onEvent: (SyncEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L)) {
            Lines(state)
            Notes(state = state, onDismiss = { onEvent(SyncEvent.Dismiss) })
            TonalPill(
                label = stringResource(R.string.settings_sync_now),
                onClick = { onEvent(SyncEvent.SyncNow) },
                enabled = !state.isSyncing,
                modifier = Modifier.padding(top = 14.dp),
            )
        }
        BasicText(
            text = stringResource(R.string.settings_sync_offline_note),
            style = HpType.body(sizeSp = 14f, color = colors.muted, lineHeightMultiple = 1.4f),
            modifier = Modifier.padding(HpSpace.XS).padding(top = HpSpace.XS),
        )
    }
}

/** The mark in its circle, the first line and the second. */
@Composable
private fun Lines(state: SyncCardState) {
    val colors = HpTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.M)) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(colors.raised, CircleShape)
                .border(1.dp, colors.hairBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (state.isSyncing) {
                HpSpinner(size = 20.dp, strokeWidth = 2.2.dp, color = colors.accent)
            } else {
                val (icon, tint) = mark(state.headline)
                HpIcon(icon = icon, size = 20.dp, tint = tint)
            }
        }
        Column(modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
            BasicText(
                text = headlineText(state.headline),
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink),
            )
            BasicText(
                text = detailText(state.detail),
                style = HpType.body(sizeSp = 14f, color = colors.muted),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** What the server refused, and what it has no room for, until dismissed. */
@Composable
private fun Notes(state: SyncCardState, onDismiss: () -> Unit) {
    val refused = state.refused
    if (refused == null && state.onlyHere.isEmpty()) return
    val colors = HpTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(top = HpSpace.M)) {
        (listOfNotNull(refused) + state.onlyHere).forEach { line ->
            BasicText(
                text = line,
                style = HpType.body(sizeSp = 14f, color = colors.destructive, lineHeightMultiple = 1.4f),
            )
        }
        val spoken = stringResource(R.string.settings_sync_dismiss_spoken)
        Box(
            modifier = Modifier.hpPress(onClick = onDismiss).semantics { contentDescription = spoken },
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicText(
                text = stringResource(R.string.settings_sync_dismiss),
                style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.accentText),
            )
        }
    }
}

@Composable
private fun mark(headline: SyncHeadline): Pair<HpIconName, Color> {
    val colors = HpTheme.colors
    return when (headline) {
        SyncHeadline.FirstDownload, SyncHeadline.Syncing -> HpUiIcons.REFRESH to colors.accent
        is SyncHeadline.UpdateRequired, is SyncHeadline.Problem -> HpUiIcons.INFO to colors.destructive
        SyncHeadline.Offline -> HpUiIcons.OFFLINE to colors.destructive
        is SyncHeadline.Synced -> HpUiIcons.CLOUD_CHECK to colors.good
        SyncHeadline.NeverSynced -> HpUiIcons.CLOUD_CHECK to colors.muted
    }
}

@Composable
private fun headlineText(headline: SyncHeadline): String = when (headline) {
    SyncHeadline.FirstDownload -> stringResource(R.string.settings_sync_first)

    SyncHeadline.Syncing -> stringResource(R.string.settings_value_syncing)

    is SyncHeadline.UpdateRequired -> stringResource(
        R.string.settings_sync_update,
        headline.message ?: stringResource(R.string.settings_sync_update_message),
    )

    SyncHeadline.Offline -> stringResource(R.string.settings_sync_offline)

    is SyncHeadline.Problem -> headline.message

    is SyncHeadline.Synced -> stringResource(R.string.settings_sync_done, headline.ago)

    SyncHeadline.NeverSynced -> stringResource(R.string.settings_sync_never)
}

@Composable
private fun detailText(detail: SyncDetail): String = when (detail) {
    is SyncDetail.Downloading -> if (detail.items > 0) {
        stringResource(R.string.settings_sync_loaded, groupDigits(detail.items))
    } else {
        stringResource(R.string.settings_sync_downloading)
    }

    SyncDetail.Uploading -> stringResource(R.string.settings_sync_uploading)

    is SyncDetail.Waiting -> if (detail.changes == 0) {
        stringResource(R.string.settings_sync_nothing_waiting)
    } else {
        pluralStringResource(
            id = R.plurals.settings_sync_waiting,
            count = detail.changes,
            groupDigits(detail.changes),
        )
    }
}
