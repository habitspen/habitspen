package com.habitspen.feature.today.grid

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpFoldHeading
import com.habitspen.core.designsystem.controls.hpLifted
import com.habitspen.core.designsystem.motion.HapticTick
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.ui.tile.HabitTile
import com.habitspen.core.ui.tile.HabitTileActions
import com.habitspen.core.ui.tile.TileMode
import com.habitspen.feature.today.R
import com.habitspen.feature.today.TodayUiState
import com.habitspen.feature.today.stepsOf
import kotlinx.coroutines.delay

/** A finished habit stays in its place this long before it goes down to Completed. */
private const val HOLD_MS = 350L
private const val JIGGLE_MS = 320

/** What the grid tells the screen. One set for its whole life (S3). */
@Immutable
internal class GridActions(
    val tile: HabitTileActions,
    val onFoldGroup: (GroupId) -> Unit,
    val onFoldCompleted: () -> Unit,
    val onEnterEditLayout: () -> Unit,
    val onArrange: (List<HabitId>) -> Unit,
    val onStep: (HabitId, Int) -> Unit,
    val onResize: (HabitId) -> Unit,
)

/** Hears of every Tile that is composed, for the test of S3. */
internal val LocalTileProbe = staticCompositionLocalOf<((HabitId) -> Unit)?> { null }

/** Something drawn in the grid, besides what only fades out. */
internal class Drawn(
    val item: GridItem,
    val isLeaving: Boolean,
    /** An empty box, too far from the screen to be seen. */
    val isFar: Boolean,
)

/** In Edit layout this has a button on its corner. */
internal val Drawn.hasButton: Boolean get() = item is TileItem && !isLeaving && !isFar

/** The day's Tiles (`today_habit_grid.dart`). It sits in the screen's scrolling column. */
@Composable
internal fun TodayGrid(
    state: TodayUiState,
    isEditing: Boolean,
    actions: GridActions,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
) {
    val motion = HpTheme.motion
    val drag = rememberEditDrag()
    val mover = remember { GridMover() }
    val request = GridRequest(
        day = state.day,
        grid = state.grid.copy(tiles = drag.ordered(state.grid.tiles)),
        isFuture = state.isFuture,
        isEditing = isEditing,
        motion = motion,
    )
    val shown = remember(request, mover.releases) { mover.next(request) }
    val scene = shown.scene
    LaunchedEffect(scene) { scene.run(motion) }
    for (habit in mover.held) {
        key(habit) {
            LaunchedEffect(Unit) {
                delay(HOLD_MS)
                mover.release(habit)
            }
        }
    }
    // The store has the new order, or says that it couldn't save it.
    LaunchedEffect(state.grid.tiles, state.notice?.id) { if (drag.lifted == null) drag.forget() }
    FarTiles(mover = mover, scene = scene, drag = drag, scroll = scroll)
    val touch = rememberTouch(state = state, isEditing = isEditing, scene = scene, actions = actions)
    DragScroll(drag = drag, touch = touch, scroll = scroll)
    val far = mover.far
    val drawn = shown.items.map { Drawn(it, isLeaving = false, isFar = it.key in far) } +
        if (scene.isMoving) scene.leaving.map { Drawn(it, isLeaving = true, isFar = it.key in far) } else emptyList()
    val steps = remember(request.grid, isEditing) {
        if (isEditing) stepsOf(request.grid.tiles) else emptyMap()
    }
    GridLayout(
        drawn = drawn,
        scene = scene,
        edit = EditLook(drag = drag, isEditing = isEditing, jiggle = jiggle(isEditing)),
        modifier = modifier
            .fillMaxWidth()
            .onPlaced { drag.grid = it }
            .pointerInput(drag, touch) { detectTileDrag(drag = drag, touch = touch) },
    ) {
        for (one in drawn) {
            key(one.item.key) {
                Standing(
                    item = one.item,
                    mode = modeOf(isLeaving = one.isLeaving, isEditing = isEditing, isFuture = state.isFuture),
                    isFar = one.isFar,
                    steps = (one.item as? TileItem)?.let { steps[it.tile.id] }.orEmpty(),
                    actions = actions,
                )
            }
        }
        if (isEditing) EditParts(drawn = drawn, drag = drag, onResize = actions.onResize)
    }
}

private fun modeOf(isLeaving: Boolean, isEditing: Boolean, isFuture: Boolean): TileMode = when {
    isLeaving -> TileMode.GHOST
    isEditing -> TileMode.EDITING
    isFuture -> TileMode.PREVIEW
    else -> TileMode.LIVE
}

@Composable
private fun rememberEditDrag(): EditDrag {
    val density = LocalDensity.current
    return remember(density) {
        with(density) {
            EditDrag(DragSizes(slack = 16.dp.toPx(), inset = 4.dp.toPx(), again = 16.dp.toPx()))
        }
    }
}

@Composable
private fun rememberTouch(state: TodayUiState, isEditing: Boolean, scene: GridScene, actions: GridActions): EditTouch {
    val latestState = rememberUpdatedState(state)
    val latestEditing = rememberUpdatedState(isEditing)
    val latestScene = rememberUpdatedState(scene)
    val haptics = rememberUpdatedState(HpTheme.haptics)
    return remember(actions) {
        EditTouch(
            scene = { latestScene.value },
            tiles = { latestState.value.grid.tiles },
            isEditing = { latestEditing.value },
            isFree = { latestState.value.isFuture },
            onEnter = actions.onEnterEditLayout,
            onLift = { haptics.value.light() },
            onTraded = { haptics.value.tick(HapticTick.LIGHT) },
            onDrop = actions.onArrange,
        )
    }
}

/** The light swing of Edit layout, from 0 to 1 and back; it stands still under Reduce motion. */
@Composable
private fun jiggle(isEditing: Boolean): (() -> Float)? {
    if (!isEditing || !HpTheme.motion.isFull) return null
    val swing = rememberInfiniteTransition(label = "EditLayoutJiggle").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = HpTheme.motion.swing(JIGGLE_MS),
        label = "EditLayoutSwing",
    )
    return { swing.value }
}

@Composable
private fun DragScroll(drag: EditDrag, touch: EditTouch, scroll: ScrollState) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize.height
    val isDragging = drag.lifted != null
    LaunchedEffect(isDragging, window) {
        if (isDragging) {
            with(density) { scrollWhileDragging(drag = drag, touch = touch, scroll = scroll, windowHeight = window) }
        }
    }
}

@Composable
private fun Standing(item: GridItem, mode: TileMode, isFar: Boolean, steps: List<Int>, actions: GridActions) {
    when (item) {
        is HeadingItem -> HpFoldHeading(
            title = item.group?.name ?: stringResource(R.string.today_completed),
            folded = item.folded,
            onToggle = { item.group?.let { actions.onFoldGroup(it.id) } ?: actions.onFoldCompleted() },
        )

        // The grid gives an empty box the size the Tile had.
        is TileItem -> if (isFar) {
            Spacer(modifier = Modifier)
        } else {
            GridTile(item = item, mode = mode, steps = steps, actions = actions)
        }
    }
}

@Composable
private fun GridTile(item: TileItem, mode: TileMode, steps: List<Int>, actions: GridActions) {
    val tile = item.tile.tile
    LocalTileProbe.current?.invoke(tile.id)
    val spoken = stringResource(R.string.today_drag_cd, tile.name)
    val earlier = stringResource(R.string.today_move_earlier, tile.name)
    val later = stringResource(R.string.today_move_later, tile.name)
    val semantics = remember(mode, tile.id, spoken, steps, actions) {
        if (mode != TileMode.EDITING) {
            Modifier
        } else {
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                customActions = steps.map { by ->
                    CustomAccessibilityAction(if (by < 0) earlier else later) {
                        actions.onStep(tile.id, by)
                        true
                    }
                }
            }
        }
    }
    HabitTile(state = tile, actions = actions.tile, modifier = semantics, mode = mode)
}

/** A button on the corner of every Tile that is built, and the lifted Tile over everything. */
@Composable
private fun EditParts(drawn: List<Drawn>, drag: EditDrag, onResize: (HabitId) -> Unit) {
    for (one in drawn) {
        val tile = (one.item as? TileItem)?.takeIf { one.hasButton }?.tile?.tile ?: continue
        key("badge", tile.id) {
            ResizeBadge(id = tile.id, name = tile.name, wide = tile.wide, onResize = onResize)
        }
    }
    val lifted = drag.lifted?.tile ?: return
    key("lifted") {
        Box(modifier = Modifier.hpLifted(HpTheme.colors, if (lifted.wide) 20.dp else 22.dp)) {
            HabitTile(state = lifted, actions = HabitTileActions(), mode = TileMode.GHOST)
        }
    }
}
