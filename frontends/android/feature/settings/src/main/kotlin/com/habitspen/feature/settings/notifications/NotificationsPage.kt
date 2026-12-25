package com.habitspen.feature.settings.notifications

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.domain.routine.ReminderTarget
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.daysPhrase
import com.habitspen.core.ui.soundName
import com.habitspen.feature.settings.R
import com.habitspen.feature.settings.navigation.NotificationsLinks
import com.habitspen.feature.settings.page.OutlinePill
import com.habitspen.feature.settings.page.SettingsListFrame
import com.habitspen.feature.settings.page.SettingsSection
import com.habitspen.feature.settings.page.cardSlice
import com.habitspen.feature.settings.page.settingsCard

@Composable
internal fun NotificationsScreen(
    viewModel: NotificationsViewModel,
    links: NotificationsLinks,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.onEvent(NotificationsEvent.Shown) }
    NotificationsContent(
        state = state,
        actions = rememberReminderActions(state) { viewModel.onEvent(NotificationsEvent.Answered(it)) },
        links = links,
        onBack = onBack,
        modifier = modifier,
    )
}

/**
 * The first **Allow notifications** asks Android; after a no it opens Android's page. Before Android
 * 13 there is no such question and asking gets no answer, so the first tap counts as a no.
 */
@Composable
internal fun rememberReminderActions(state: NotificationsUiState, onAnswered: (Boolean) -> Unit): ReminderActions {
    val context = LocalContext.current
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onAnswered)
    return ReminderActions(
        onAllow = {
            when {
                state.canOpenSettings -> openNotificationSettings(context)

                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                    question.launch(Manifest.permission.POST_NOTIFICATIONS)

                else -> onAnswered(false)
            }
        },
        onSettings = { openNotificationSettings(context) },
        onOnTime = { openOnTimeSettings(context) },
    )
}

/** Whether reminders come through, and everything that can ring (ST-04, stage-d-reminders.md §6). */
@Composable
internal fun NotificationsContent(
    state: NotificationsUiState,
    actions: ReminderActions,
    links: NotificationsLinks,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = state.rows
    SettingsListFrame(title = stringResource(R.string.settings_notifications), onBack = onBack, modifier = modifier) {
        item(key = "card") {
            SettingsSection(
                title = stringResource(R.string.settings_reminders_heading),
                description = stringResource(R.string.settings_reminders_line),
            ) {
                ReminderStatusCard(state = state, actions = actions)
            }
        }
        if (rows == null) return@SettingsListFrame
        item(key = "heading") {
            SettingsSection(
                title = stringResource(R.string.settings_what_rings_heading),
                description = stringResource(R.string.settings_what_rings_line),
                modifier = Modifier.padding(top = HpSpace.XL),
            ) {
                if (rows.isEmpty()) NothingRings()
            }
        }
        itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
            RingRowItem(
                row = row,
                isFirst = index == 0,
                isLast = index == rows.lastIndex,
                onOpen = {
                    when (val target = row.target) {
                        is ReminderTarget.OfHabit -> links.onEditHabit(target.id.value)
                        is ReminderTarget.OfRoutine -> links.onEditRoutine(target.id.value)
                    }
                },
            )
        }
        item(key = "times") {
            OutlinePill(
                label = stringResource(R.string.settings_change_times),
                icon = null,
                onClick = links.onOpenTiles,
                modifier = Modifier.padding(top = HpSpace.M),
            )
        }
    }
}

private val RingRow.key: String
    get() = when (target) {
        is ReminderTarget.OfHabit -> "habit:${target.id.value}"
        is ReminderTarget.OfRoutine -> "routine:${target.id.value}"
    }

@Composable
private fun NothingRings() {
    val colors = HpTheme.colors
    BasicText(
        text = stringResource(R.string.settings_nothing_rings),
        modifier = Modifier.fillMaxWidth().settingsCard(colors).padding(HpSpace.L),
        style = HpType.body(color = colors.muted, lineHeightMultiple = 1.45f),
    )
}

/** A Routine or a habit with its time; a tap opens its editor (`_WhatRingsRow`). */
@Composable
private fun RingRowItem(row: RingRow, isFirst: Boolean, isLast: Boolean, onOpen: () -> Unit) {
    val colors = HpTheme.colors
    val time = clockText(row.time)
    val days = daysPhrase(row.days)
    val line = if (row.sound == null) {
        stringResource(R.string.settings_rings_habit, days)
    } else {
        stringResource(R.string.settings_rings_routine, soundName(row.sound), days)
    }
    val spoken = stringResource(R.string.settings_rings_spoken, row.name, time, line)
    val dot = if (row.sound == null) {
        HabitColors.forHabit(row.color, colors.isDark)
    } else {
        HabitColors.forRoutine(row.color, colors.isDark)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cardSlice(colors = colors, isFirst = isFirst, isLast = isLast)
            .padding(horizontal = 6.dp)
            .padding(top = if (isFirst) 6.dp else 0.dp, bottom = if (isLast) 6.dp else 0.dp),
    ) {
        if (!isFirst) {
            Box(Modifier.fillMaxWidth().padding(horizontal = HpSpace.M).height(1.dp).background(colors.line))
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .hpPress(onClick = onOpen, pressedScale = 0.97f)
                .semantics(mergeDescendants = true) { contentDescription = spoken }
                .heightIn(min = 60.dp)
                .padding(horizontal = HpSpace.M, vertical = HpSpace.S),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RingTime(time)
            Box(Modifier.size(10.dp).background(color = dot.color, shape = CircleShape))
            Column(
                modifier = Modifier.weight(1f).padding(start = HpSpace.M, end = HpSpace.S),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                BasicText(
                    text = row.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(weight = FontWeight.Bold, color = colors.ink).forName(row.name),
                )
                BasicText(
                    text = line,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = HpType.body(sizeSp = 14f, weight = FontWeight.Medium, color = colors.muted),
                )
            }
            HpIcon(icon = HpUiIcons.CR, size = 16.dp, tint = colors.offSurface, strokeWidth = 2.1f)
        }
    }
}

/** "7:00" large, "AM" small behind it; with a 24-hour clock the time alone. */
@Composable
private fun RingTime(time: String) {
    val colors = HpTheme.colors
    val small = HpType.body(sizeSp = 14f, weight = FontWeight.SemiBold, color = colors.muted).toSpanStyle()
    val clock = time.substringBefore(' ')
    BasicText(
        text = buildAnnotatedString {
            append(clock)
            withStyle(small) { append(time.removePrefix(clock)) }
        },
        modifier = Modifier.defaultMinSize(minWidth = 78.dp).padding(end = HpSpace.XS),
        style = HpType.display(sizeSp = 18f, color = colors.ink, letterSpacingSp = -0.4f),
    )
}
