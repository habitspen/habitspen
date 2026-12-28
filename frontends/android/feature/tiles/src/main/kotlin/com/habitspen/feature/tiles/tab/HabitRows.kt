package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpRaisedButton
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.core.designsystem.theme.hpTopHighlight
import com.habitspen.core.model.Importance
import com.habitspen.core.ui.clockText
import com.habitspen.core.ui.daysText
import com.habitspen.core.ui.logLabel
import com.habitspen.core.ui.weightLabel
import com.habitspen.feature.tiles.R

private const val ROW_PRESSED_SCALE = 0.98f
private const val ICON_FILL_ALPHA = 0.24f

/** Told each time a habit's row or a timeline card is composed, so a test can count (S3). */
internal val LocalRowProbe = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** Days · type · Routines · reminder, as a habit's row says them. */
@Composable
private fun metaText(row: HabitRowState): String = listOfNotNull(
    daysText(row.days),
    logLabel(row.look.kind),
    row.routineNames.joinToString(", ").ifEmpty { null },
    row.reminder?.let { clockText(it).replace(oldChar = ' ', newChar = '\u00A0') },
).joinToString(" · ")

/** One active habit. [selected] is null outside Group mode, where a tap edits instead. */
@Composable
internal fun HabitRow(row: HabitRowState, selected: Boolean?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    LocalRowProbe.current?.invoke(row.look.id.value)
    val colors = HpTheme.colors
    val meta = metaText(row)
    val description = if (selected == null) {
        stringResource(R.string.tiles_row_edit, row.look.name, meta, weightLabel(row.importance))
    } else {
        stringResource(R.string.tiles_row_select, row.look.name, meta)
    }
    val shape = RoundedCornerShape(HpRadii.R20)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = ROW_PRESSED_SCALE)
            .hpTopHighlight(colors.hairTopHighlight, HpRadii.R20)
            .background(color = colors.card, shape = shape)
            .border(
                width = if (selected == true) 2.dp else 1.dp,
                color = if (selected == true) colors.accent else colors.hairBorder,
                shape = shape,
            )
            .clearAndSetSemantics {
                contentDescription = description
                if (selected != null) this.selected = selected
                onClick {
                    onClick()
                    true
                }
            }
            // The edge takes its own width inside today's row, so a ticked one is wider and higher.
            .padding(
                horizontal = if (selected == true) 14.dp else 13.dp,
                vertical = if (selected == true) 12.dp else 11.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HabitBadge(look = row.look, modifier = Modifier.padding(end = HpSpace.M))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            BasicText(
                text = row.look.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = rowTitleStyle(color = colors.ink).forName(row.look.name),
            )
            BasicText(
                text = meta,
                style = rowSubtitleStyle(color = colors.muted),
            )
        }
        RowEnd(selected = selected, importance = row.importance)
    }
}

/** What closes a habit's row: its select mark in Group mode, else its importance and a chevron. */
@Composable
private fun RowEnd(selected: Boolean?, importance: Importance) {
    Spacer(modifier = Modifier.width(10.dp))
    if (selected != null) {
        SelectMark(selected = selected)
    } else {
        ImportanceDots(importance = importance)
        Spacer(modifier = Modifier.width(HpSpace.S))
        HpIcon(icon = HpUiIcons.CR, size = 18.dp, tint = HpTheme.colors.muted)
    }
}

/** A habit's icon on its own colour's tint. */
@Composable
internal fun HabitBadge(look: HabitLook, modifier: Modifier = Modifier) {
    val color = HabitColors.forPalette(look.color.palette, HpTheme.colors.isDark)
    Box(
        modifier = modifier.size(42.dp).background(color = color.tint, shape = RoundedCornerShape(HpRadii.R14)),
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(
            icon = resolveHabitIcon(icon = look.icon, kind = look.kind, color = look.color),
            size = 24.dp,
            active = true,
            tint = color.color,
            fillColor = color.color.copy(alpha = ICON_FILL_ALPHA),
            accent = color.color,
        )
    }
}

/** The round tick at a row's end in Group mode. */
@Composable
private fun SelectMark(selected: Boolean) {
    val colors = HpTheme.colors
    Box(
        modifier = Modifier
            .size(26.dp)
            .background(color = if (selected) colors.callToActionBackground else Color.Transparent, shape = CircleShape)
            .border(
                width = 2.dp,
                color = if (selected) colors.callToActionBackground else colors.lineStrong,
                shape = CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) HpIcon(icon = HpUiIcons.CHECK, size = 14.dp, tint = colors.callToActionForeground)
    }
}

@Composable
private fun ImportanceDots(importance: Importance) {
    val colors = HpTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(HpSpace.XS)) {
        for (dot in Importance.entries) {
            val on = dot.ordinal <= importance.ordinal
            Box(modifier = Modifier.size(7.dp).background(if (on) colors.ink else colors.line, CircleShape))
        }
    }
}

/** The "Archived · N" fold and, open, the archived habits with **Restore**. */
@Composable
internal fun ArchivedHabits(state: TilesUiState, onEvent: (TilesEvent) -> Unit, onOpen: (String) -> Unit) {
    if (state.archived.isEmpty()) return
    val open = state.archivedOpen || state.activeCount == 0
    ArchivedHeading(count = state.archived.size, open = open, onToggle = { onEvent(TilesEvent.ToggleArchived) })
    if (!open) return
    val rowHeight = rowGuess()
    NearColumn(
        rows = state.archived,
        near = rememberNearRows(atOnce = ROWS_AT_ONCE),
        keyOf = { it.id.value },
        guess = { rowHeight + HpSpace.M },
    ) { index, habit ->
        ArchivedRow(
            look = habit,
            onOpen = { onOpen(habit.id.value) },
            onRestore = { onEvent(TilesEvent.Restore(habit.id)) },
            modifier = Modifier.padding(top = if (index == 0) 0.dp else HpSpace.M),
        )
    }
}

@Composable
private fun ArchivedHeading(count: Int, open: Boolean, onToggle: () -> Unit) {
    val colors = HpTheme.colors
    val description = stringResource(R.string.tiles_archived_label, count)
    val spokenState = stringResource(if (open) R.string.tiles_archived_shown else R.string.tiles_archived_hidden)
    Row(
        modifier = Modifier
            .padding(top = 10.dp)
            .hpPress(onClick = onToggle, pressedScale = ROW_PRESSED_SCALE)
            .clearAndSetSemantics {
                contentDescription = description
                stateDescription = spokenState
                onClick {
                    onToggle()
                    true
                }
            }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        HpIcon(icon = if (open) HpUiIcons.DOWN else HpUiIcons.CR, size = 16.dp, tint = colors.muted)
        BasicText(
            text = stringResource(R.string.tiles_archived, count),
            style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.muted),
        )
    }
}

@Composable
internal fun ArchivedRow(look: HabitLook, onOpen: () -> Unit, onRestore: () -> Unit, modifier: Modifier = Modifier) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(HpRadii.R20)
    val openDescription = stringResource(R.string.tiles_archived_open, look.name)
    val restoreDescription = stringResource(R.string.tiles_restore_name, look.name)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.line, shape = shape)
            .hpTopHighlight(colors.hairTopHighlight, HpRadii.R20)
            .padding(start = 13.dp, top = 11.dp, end = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .hpPress(onClick = onOpen, pressedScale = ROW_PRESSED_SCALE)
                .describedAs(openDescription),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HpSpace.M),
        ) {
            Box(
                modifier = Modifier.size(42.dp).background(colors.tint, RoundedCornerShape(HpRadii.R14)),
                contentAlignment = Alignment.Center,
            ) {
                HpIcon(
                    icon = resolveHabitIcon(icon = look.icon, kind = look.kind, color = look.color),
                    size = 22.dp,
                    tint = colors.offSurface,
                )
            }
            ArchivedName(name = look.name, modifier = Modifier.weight(1f))
        }
        HpRaisedButton(
            onClick = onRestore,
            modifier = Modifier.describedAs(restoreDescription),
            contentPadding = PaddingValues(horizontal = HpSpace.L),
        ) {
            BasicText(
                text = stringResource(R.string.tiles_restore),
                style = HpType.body(sizeSp = 15f, weight = FontWeight.Bold, color = colors.onSurfaceStrong),
            )
        }
    }
}

/** What TalkBack says for a control instead of the words drawn in it. */
internal fun Modifier.describedAs(description: String): Modifier = semantics { contentDescription = description }

/** A row's name: today's app sets it 1.2 lines high. */
@Composable
@ReadOnlyComposable
internal fun rowTitleStyle(color: Color): TextStyle =
    HpType.body(sizeSp = 16.5f, weight = FontWeight.Bold, color = color, lineHeightMultiple = 1.2f)

/** The line under a row's name, 1.3 lines high. */
@Composable
@ReadOnlyComposable
internal fun rowSubtitleStyle(color: Color): TextStyle =
    HpType.body(sizeSp = 14f, color = color, lineHeightMultiple = 1.3f)

/** An archived habit's name over the promise that its history stays. */
@Composable
private fun ArchivedName(name: String, modifier: Modifier = Modifier) {
    val muted = HpTheme.colors.muted
    val line = HpType.INHERITED_LINE
    Column(modifier = modifier) {
        BasicText(
            text = name,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.Bold,
                color = muted,
                lineHeightMultiple = line,
            ).forName(name),
        )
        BasicText(
            text = stringResource(R.string.tiles_history_kept),
            style = HpType.body(sizeSp = 14f, color = muted, lineHeightMultiple = line),
        )
    }
}
