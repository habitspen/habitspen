package com.habitspen.feature.tiles.tab

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpCircleButton
import com.habitspen.core.designsystem.icons.HpIcon
import com.habitspen.core.designsystem.icons.HpUiIcons
import com.habitspen.core.designsystem.icons.resolveHabitIcon
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpRadii
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.designsystem.theme.forName
import com.habitspen.feature.tiles.R

private const val SHIFT_MS = 200
private const val GRIP_STROKE = 2.6f

/** How tall a habit's row and a Group's heading are, while their names fit beside the 48 dp handle. */
private val ITEM_GUESS = 66.dp
private val HEADING_GUESS = 58.dp
private val LIFT_BLUR = 8.dp
private val LIFT_DROP = 9.dp

/**
 * Reorder mode (G23): one row each, dragged by its handle or stepped with its arrows. With hundreds of
 * habits only the rows near the screen are built at once.
 */
@Composable
internal fun ReorderList(state: TilesUiState, onEvent: (TilesEvent) -> Unit, modifier: Modifier = Modifier) {
    // The order as dropped, until the store has caught up.
    var rows by remember(state.reorder, state.notice?.id) { mutableStateOf(state.reorder) }
    val drag = remember { RowDrag() }
    val near = rememberNearRows(atOnce = ROWS_AT_ONCE)
    val spacing = with(LocalDensity.current) { HpSpace.S.toPx() }
    val visible = remember(rows, drag.key) { visibleRows(rows, drag.key) }
    val drop by rememberUpdatedState {
        drag.drop(visible, spacing)?.let { (from, to) ->
            val start = rows.indexOf(visible[from])
            val end = rows.indexOf(visible[to])
            rows = movedRows(rows = rows, from = start, to = end)
            onEvent(TilesEvent.DropRow(key = visible[from].key, to = end))
        }
    }
    // Read as a whole number, so a drag composes the rows only when the gap moves (S1).
    val to by remember(visible, spacing) { derivedStateOf { drag.target(visible, spacing) } }
    NearColumn(
        rows = visible,
        near = near,
        keyOf = { it.key },
        guess = { HpSpace.S + if (it is ReorderRow.Heading) HEADING_GUESS else ITEM_GUESS },
        modifier = modifier,
        onTop = { drag.key },
    ) { index, row ->
        ReorderEntry(
            row = row,
            isFirst = index == 0,
            drag = drag,
            aside = drag.stepAside(visible, index, to, spacing),
            onDrop = { drop() },
            onEvent = onEvent,
        )
    }
}

/**
 * One row in its place, lifted or stepped [aside] by a drag. A row nothing has changed for isn't
 * built again, so a step with an arrow stays quick however long the list is.
 */
@Composable
private fun ReorderEntry(
    row: ReorderRow,
    isFirst: Boolean,
    drag: RowDrag,
    aside: Float,
    onDrop: () -> Unit,
    onEvent: (TilesEvent) -> Unit,
) {
    val shift = animateFloatAsState(
        targetValue = aside,
        animationSpec = HpTheme.motion.motionTween(durationMs = SHIFT_MS),
        label = "ReorderShift",
    )
    val handle = Modifier.dragHandle(drag = drag, key = row.key, onDrop = onDrop)
    // The gap above belongs to the place, not to the row, so it isn't part of the row's height.
    val gap = Modifier.padding(top = if (isFirst) 0.dp else HpSpace.S)
    Box(modifier = gap.draggedRow(drag = drag, key = row.key, aside = { shift.value })) {
        ReorderRowContent(row = row, modifier = handle, onEvent = onEvent)
    }
}

/** Only the handle that began a drag moves it and ends it: a second finger on another one does nothing. */
private fun Modifier.dragHandle(drag: RowDrag, key: String, onDrop: () -> Unit): Modifier = pointerInput(key) {
    var isMine = false
    try {
        detectDragGestures(
            onDragStart = { isMine = drag.start(key) },
            onDragEnd = { if (isMine) onDrop() },
            onDragCancel = { if (isMine) drag.stop() },
            onDrag = { change, amount ->
                change.consume()
                if (isMine) drag.pull(amount.y)
            },
        )
    } finally {
        // A row taken off the screen in the middle of its drag must not keep the others from theirs.
        if (isMine && drag.key == key) drag.stop()
    }
}

/** Lifts the dragged row over the others, which [aside] moves out of its way. */
private fun Modifier.draggedRow(drag: RowDrag, key: String, aside: () -> Float): Modifier = this
    .onSizeChanged { drag.measured(key, it.height) }
    .graphicsLayer {
        val dragged = drag.key == key
        translationY = when {
            dragged -> drag.offset
            drag.key != null -> aside()
            else -> 0f
        }
    }
    // Today's app raises the row and the gap under it, so its shadow lies darkest below the card.
    .dropShadow(RoundedCornerShape(HpRadii.R20)) {
        radius = LIFT_BLUR.toPx()
        offset = Offset(x = 0f, y = LIFT_DROP.toPx())
        color = HpColors.RaisedShadow
        alpha = if (drag.key == key) 1f else 0f
    }

@Composable
private fun ReorderRowContent(row: ReorderRow, modifier: Modifier, onEvent: (TilesEvent) -> Unit) {
    LocalRowProbe.current?.invoke(row.key)
    when (row) {
        is ReorderRow.Heading -> HeadingRow(row = row, modifier = modifier, onEvent = onEvent)
        is ReorderRow.Item -> ItemRow(row = row, modifier = modifier, onEvent = onEvent)
    }
}

@Composable
private fun HeadingRow(row: ReorderRow.Heading, modifier: Modifier, onEvent: (TilesEvent) -> Unit) {
    val colors = HpTheme.colors
    val name = row.group.name
    ReorderFrame(
        color = colors.surface,
        minHeight = 56,
        padding = PaddingValues(start = 5.dp, top = 5.dp, end = 9.dp, bottom = 5.dp),
    ) {
        DragHandle(description = stringResource(R.string.tiles_drag_group, name), modifier = modifier)
        BasicText(
            text = name,
            modifier = Modifier.weight(1f).padding(start = 2.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = colors.muted).forName(name),
        )
        StepButtons(
            up = stringResource(R.string.tiles_move_group_up, name),
            down = stringResource(R.string.tiles_move_group_down, name),
            canUp = row.canUp,
            canDown = row.canDown,
            onStep = { onEvent(TilesEvent.StepGroup(row.group.id, it)) },
        )
    }
}

@Composable
private fun ItemRow(row: ReorderRow.Item, modifier: Modifier, onEvent: (TilesEvent) -> Unit) {
    val colors = HpTheme.colors
    val look = row.look
    val color = HabitColors.forPalette(look.color.palette, colors.isDark)
    ReorderFrame(
        color = colors.card,
        minHeight = 64,
        padding = PaddingValues(start = 5.dp, top = 9.dp, end = 9.dp, bottom = 9.dp),
    ) {
        DragHandle(description = stringResource(R.string.tiles_drag, look.name), modifier = modifier)
        Box(
            modifier = Modifier.size(40.dp).background(color.tint, RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            HpIcon(
                icon = resolveHabitIcon(icon = look.icon, kind = look.kind, color = look.color),
                size = 21.dp,
                active = true,
                tint = color.color,
                fillColor = color.color.copy(alpha = 0.24f),
                accent = color.color,
            )
        }
        BasicText(
            text = look.name,
            modifier = Modifier.weight(1f).padding(start = 10.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = HpType.body(sizeSp = 16f, weight = FontWeight.Bold, color = colors.ink).forName(look.name),
        )
        StepButtons(
            up = stringResource(R.string.tiles_move_up, look.name),
            down = stringResource(R.string.tiles_move_down, look.name),
            canUp = row.canUp,
            canDown = row.canDown,
            onStep = { onEvent(TilesEvent.StepHabit(look.id, it)) },
        )
    }
}

@Composable
private fun ReorderFrame(
    color: Color,
    minHeight: Int,
    padding: PaddingValues,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(HpRadii.R20)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = minHeight.dp)
            .background(color = color, shape = shape)
            .border(width = 1.dp, color = HpTheme.colors.hairBorder, shape = shape)
            .padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
private fun DragHandle(description: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(48.dp).semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        HpIcon(icon = HpUiIcons.GRIP, size = 20.dp, tint = HpTheme.colors.muted, strokeWidth = GRIP_STROKE)
    }
}

@Composable
private fun StepButtons(up: String, down: String, canUp: Boolean, canDown: Boolean, onStep: (Int) -> Unit) {
    Row(
        modifier = Modifier.padding(start = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HpCircleButton(
            icon = HpUiIcons.UP,
            iconSize = 18.dp,
            contentDescription = up,
            onClick = { onStep(-1) },
            diameter = 44.dp,
            enabled = canUp,
            raised = true,
        )
        HpCircleButton(
            icon = HpUiIcons.DOWN,
            iconSize = 18.dp,
            contentDescription = down,
            onClick = { onStep(1) },
            diameter = 44.dp,
            enabled = canDown,
            raised = true,
        )
    }
}
