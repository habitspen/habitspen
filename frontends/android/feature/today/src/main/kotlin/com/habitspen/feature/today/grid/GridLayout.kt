package com.habitspen.feature.today.grid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpEasing
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.ui.tile.PackItem
import com.habitspen.core.ui.tile.packTiles
import kotlin.math.roundToInt

private const val BADGE_POP_MS = 420
private const val BADGE_FADE_MS = 140

// What fades out lies over what takes its place, as in today's app; under the Edit layout buttons.
private const val LEAVING_Z = 0.5f
private const val BADGE_FROM = 0.6f
private const val SLOT_ALPHA = 0.22f
private const val LIFTED_SCALE = 1.04f
private const val SWING_DEGREES = 0.5f
private val GAP = 12.dp
private val HEADING_GAP = 10.dp
private val WIDE_HEIGHT = 64.dp
private val COMPACT_HEIGHT = 114.dp

/** How Edit layout looks: the lifted Tile, and the swing of the others. */
internal class EditLook(val drag: EditDrag, val isEditing: Boolean, val jiggle: (() -> Float)?)

/** What moves in Edit layout's buttons, read while drawing. */
private class BadgeLook(val pop: Animatable<Float, *>, val alpha: State<Float>)

/** Something measured, with its place. */
private class Spot(val one: Drawn, val placeable: Placeable, val rect: Rect)

/**
 * Lays the grid out with [packTiles]. The content is one child for each of [drawn], then in Edit
 * layout a button for each Tile that has one and the lifted Tile. All movement is a
 * translation of the finished pictures; only the grid's height changes from frame to frame.
 */
@Composable
internal fun GridLayout(
    drawn: List<Drawn>,
    scene: GridScene,
    edit: EditLook,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val badges = rememberBadgeLook(edit)
    Layout(
        content = content,
        modifier = modifier.layout { measurable, constraints ->
            val grid = measurable.measure(constraints)
            layout(width = grid.width, height = scene.heightOnTheWay(grid.height)) { grid.place(x = 0, y = 0) }
        },
    ) { measurables, constraints ->
        val standing = measureStanding(drawn, measurables, constraints.maxWidth, scene)
        val height = standing.maxOfOrNull { if (it.one.isLeaving) 0f else it.rect.bottom }?.roundToInt() ?: 0
        val tiles = standing.filter { it.one.hasButton }
        val extra = measurables.drop(drawn.size)
        val buttons = extra.take(tiles.size).map { it.measure(Constraints()) }
        val start = edit.drag.start
        val lifted = extra.getOrNull(tiles.size)?.measure(Constraints.fixedWidth(start.width.roundToInt()))
        layout(width = constraints.maxWidth, height = height) {
            placeStanding(standing, scene, edit)
            tiles.zip(buttons).forEach { (tile, button) -> placeBadge(tile, button, scene, badges) }
            lifted?.placeWithLayer(x = start.left.roundToInt(), y = start.top.roundToInt(), zIndex = 2f) {
                val away = edit.drag.offset(scene.places ?: GridPlaces.NOWHERE)
                translationX = away.x
                translationY = away.y
                scaleX = LIFTED_SCALE
                scaleY = LIFTED_SCALE
            }
        }
    }
}

/** The buttons pop in when Edit layout starts and hide while a Tile is lifted. */
@Composable
private fun rememberBadgeLook(edit: EditLook): BadgeLook {
    val motion = HpTheme.motion
    val pop = remember(edit.isEditing) { Animatable(if (edit.isEditing && motion.isFull) 0f else 1f) }
    LaunchedEffect(pop) {
        pop.animateTo(
            targetValue = 1f,
            animationSpec = motion.spring(durationMs = BADGE_POP_MS, easing = HpEasing.Spring),
        )
    }
    val alpha = animateFloatAsState(
        targetValue = if (edit.drag.lifted == null) 1f else 0f,
        animationSpec = motion.fade(durationMs = BADGE_FADE_MS),
        label = "ResizeBadges",
    )
    return BadgeLook(pop = pop, alpha = alpha)
}

private fun MeasureScope.measureStanding(
    drawn: List<Drawn>,
    measurables: List<Measurable>,
    width: Int,
    scene: GridScene,
): List<Spot> {
    val gap = GAP.roundToPx()
    val half = ((width - gap) / 2).coerceAtLeast(0)
    val known = scene.visible().rects
    val placeables = drawn.mapIndexed { i, one ->
        val item = one.item
        val itemWidth = when {
            one.isLeaving -> scene.oldPlace(item.key)?.width?.roundToInt() ?: half
            item.wide -> width
            else -> half
        }
        measurables[i].measure(Constraints.fixedWidth(itemWidth))
    }
    val here = drawn.indices.filter { !drawn[it].isLeaving }
    // A far Tile is an empty box: it keeps the height it had, or is given the usual one.
    val heights = here.associateWith { i ->
        placeables[i].height.takeIf { it > 0 }
            ?: known[drawn[i].item.key]?.height?.roundToInt()
            ?: (if (drawn[i].item.wide) WIDE_HEIGHT else COMPACT_HEIGHT).roundToPx()
    }
    val packed = packTiles(
        items = here.map { i ->
            val isHeading = drawn[i].item is HeadingItem
            PackItem(
                wide = drawn[i].item.wide,
                height = heights.getValue(i),
                breakBefore = if (isHeading) HEADING_GAP.roundToPx() else 0,
                tight = isHeading,
            )
        },
        gap = gap,
    )
    val rects = here.zip(packed.spots).associate { (i, spot) ->
        val left = if (spot.column == 0) 0 else half + gap
        i to Rect(
            left = left.toFloat(),
            top = spot.top.toFloat(),
            right = (left + placeables[i].width).toFloat(),
            bottom = (spot.top + heights.getValue(i)).toFloat(),
        )
    }
    scene.placed(
        GridPlaces(rects = rects.entries.associate { drawn[it.key].item.key to it.value }, height = packed.height),
    )
    return drawn.indices.map { i ->
        val rect = rects[i] ?: scene.oldPlace(drawn[i].item.key) ?: Rect.Zero
        Spot(one = drawn[i], placeable = placeables[i], rect = rect)
    }
}

private fun Placeable.PlacementScope.placeStanding(standing: List<Spot>, scene: GridScene, edit: EditLook) {
    var number = 0
    for (spot in standing) {
        val item = spot.one.item
        val x = spot.rect.left.roundToInt()
        val y = spot.rect.top.roundToInt()
        if (spot.one.isLeaving) {
            spot.placeable.placeWithLayer(x = x, y = y, zIndex = LEAVING_Z) { with(scene) { drawLeaving(item) } }
            continue
        }
        val isEven = number % 2 == 0
        if (item is TileItem) number++
        spot.placeable.placeWithLayer(x = x, y = y) {
            with(scene) { drawStanding(item, spot.rect) }
            if (item is TileItem) drawEditing(item, edit, isEven)
        }
    }
}

/** In Edit layout a Tile swings, its neighbours the other way; the lifted one leaves a faint slot. */
private fun GraphicsLayerScope.drawEditing(item: TileItem, edit: EditLook, isEven: Boolean) {
    if (edit.drag.lifted?.id == item.tile.id) {
        alpha = SLOT_ALPHA
        return
    }
    val swing = edit.jiggle?.invoke() ?: return
    rotationZ = ((if (isEven) 1f - swing else swing) * 2f - 1f) * SWING_DEGREES
}

private fun Placeable.PlacementScope.placeBadge(tile: Spot, button: Placeable, scene: GridScene, look: BadgeLook) {
    val x = tile.rect.right - 34.dp.toPx()
    val y = tile.rect.top - 14.dp.toPx()
    button.placeWithLayer(x = x.roundToInt(), y = y.roundToInt(), zIndex = 1f) {
        with(scene) { drawStanding(tile.one.item, tile.rect) }
        val scale = BADGE_FROM + (1f - BADGE_FROM) * look.pop.value
        scaleX = scale
        scaleY = scale
        alpha = look.alpha.value
    }
}
