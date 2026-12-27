package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpConfirmCard
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.hpPress
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.hpInsideEdge
import com.habitspen.core.model.GroupId
import com.habitspen.feature.tiles.R
import com.habitspen.feature.tiles.editor.GroupForm
import com.habitspen.feature.tiles.editor.GroupFormLabels

private val SHEET_ROW_RADIUS = 18.dp

/** The move sheet and the two group sheets (G20, G21). */
@Composable
internal fun TilesSheets(state: TilesUiState, onEvent: (TilesEvent) -> Unit) {
    // What the sheet showed stays on it while it slides away.
    var last by remember { mutableStateOf(state.sheet) }
    val asked = state.sheet
    if (asked != null) last = asked
    val shown = last ?: return
    val close = { onEvent(TilesEvent.CloseSheet) }
    HpSheet(visible = asked != null, onDismiss = close, onClosed = { last = null }) {
        when (shown) {
            is TilesSheet.MoveTo -> MoveSheet(sheet = shown, onEvent = onEvent)

            is TilesSheet.NewGroup -> GroupForm(
                labels = GroupFormLabels(
                    title = stringResource(R.string.tiles_group_new_title),
                    save = stringResource(R.string.tiles_group_create),
                ),
                groups = shown.groups,
                onSave = { onEvent(TilesEvent.CreateGroup(it)) },
                onCancel = close,
            )

            is TilesSheet.EditGroup -> key(shown.group.id.value) {
                EditGroupForm(sheet = shown, onEvent = onEvent, onCancel = close)
            }
        }
        // Inside the sheet, which is what turns pale behind the card.
        DeleteGroupDialog(sheet = asked, onEvent = onEvent)
    }
}

@Composable
private fun EditGroupForm(sheet: TilesSheet.EditGroup, onEvent: (TilesEvent) -> Unit, onCancel: () -> Unit) {
    GroupForm(
        labels = GroupFormLabels(
            title = stringResource(R.string.tiles_group_edit_title),
            save = stringResource(R.string.tiles_save),
        ),
        groups = sheet.groups,
        renaming = sheet.group,
        onSave = { onEvent(TilesEvent.RenameGroup(it)) },
        onCancel = onCancel,
    ) {
        val label = stringResource(R.string.tiles_group_delete)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .hpPress(onClick = { onEvent(TilesEvent.AskDeleteGroup) })
                .defaultMinSize(minHeight = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = label,
                style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = HpTheme.colors.destructive),
            )
        }
    }
}

@Composable
private fun DeleteGroupDialog(sheet: TilesSheet?, onEvent: (TilesEvent) -> Unit) {
    if (sheet !is TilesSheet.EditGroup || !sheet.confirmDelete) return
    val body = if (sheet.habitCount == 0) {
        stringResource(R.string.tiles_group_delete_empty)
    } else {
        pluralStringResource(id = R.plurals.tiles_group_delete_body, count = sheet.habitCount, sheet.habitCount)
    }
    HpConfirmCard(
        title = stringResource(R.string.tiles_group_delete_title, sheet.group.name),
        body = body,
        confirmLabel = stringResource(R.string.tiles_group_delete),
        cancelLabel = stringResource(R.string.tiles_keep_it),
        onConfirm = { onEvent(TilesEvent.DeleteGroup) },
        onCancel = { onEvent(TilesEvent.KeepGroup) },
    )
}

/** **New group…**, every group and **No group**. */
@Composable
private fun MoveSheet(sheet: TilesSheet.MoveTo, onEvent: (TilesEvent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = HpSpace.PAGE_PADDING, top = HpSpace.L, end = HpSpace.PAGE_PADDING, bottom = HpSpace.XL),
        verticalArrangement = Arrangement.spacedBy(HpSpace.S),
    ) {
        BasicText(
            text = pluralStringResource(id = R.plurals.tiles_move_title, count = sheet.count, sheet.count),
            style = HpType.display(sizeSp = 22f, weight = FontWeight.SemiBold, color = HpTheme.colors.ink),
            modifier = Modifier.padding(bottom = HpSpace.S),
        )
        MoveRow(label = stringResource(R.string.tiles_move_new_group), plus = true) {
            onEvent(TilesEvent.AskNewGroup)
        }
        for (group in sheet.groups) {
            val id: GroupId = group.id
            key(id.value) {
                MoveRow(label = group.name) { onEvent(TilesEvent.MoveTo(id)) }
            }
        }
        MoveRow(label = stringResource(R.string.tiles_no_group), quiet = true) { onEvent(TilesEvent.MoveTo(null)) }
    }
}

@Composable
private fun MoveRow(label: String, plus: Boolean = false, quiet: Boolean = false, onClick: () -> Unit) {
    val colors = HpTheme.colors
    val shape = RoundedCornerShape(SHEET_ROW_RADIUS)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .hpPress(onClick = onClick, pressedScale = 0.98f)
            .background(color = colors.card, shape = shape)
            .border(width = 1.dp, color = colors.hairBorder, shape = shape)
            .heightIn(min = 54.dp)
            .hpInsideEdge()
            .padding(horizontal = HpSpace.L, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (plus) HpIcon(icon = HpUiIcons.PLUS, size = 18.dp, tint = colors.ink)
        BasicText(
            text = label,
            style = HpType.body(
                sizeSp = 16f,
                weight = FontWeight.Bold,
                color = if (quiet) colors.muted else colors.ink,
            ),
        )
    }
}
