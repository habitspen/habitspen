package com.habitspen.feature.today.grid

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

/** The far Tiles are looked for again after this share of a screen was scrolled. */
private const val LOOKS_PER_SCREEN = 8

/** A Tile becomes an empty box this many screens away, and is built again a bit earlier. */
private const val FAR_SCREENS = 1.5f
private const val NEAR_SCREENS = 1f

/**
 * Keeps Tiles far from the screen as empty boxes of their own size, also in Edit layout and while a
 * part folds (S7): a tick, another day or an opened Group then builds only what can be seen. A
 * hidden tab isn't placed and so doesn't know where it is: it looks only while it is shown, from its
 * first frame on.
 */
@Composable
internal fun FarTiles(mover: GridMover, scene: GridScene, drag: EditDrag, scroll: ScrollState) {
    val window = LocalWindowInfo.current.containerSize.height.coerceAtLeast(LOOKS_PER_SCREEN)
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(scene, window, owner) {
        owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            withFrameNanos {}
            val step = window / LOOKS_PER_SCREEN
            val from = scroll.value / step
            snapshotFlow {
                val now = scroll.value / step
                // A short movement isn't disturbed, unless the person scrolls away meanwhile.
                val waits = scene.isMoving && scene.move.isShort && now == from
                if (waits) null else scene.places?.let { Look(places = it, step = now, isMoving = scene.isMoving) }
            }.collect { look ->
                val places = look?.places ?: return@collect
                val top = drag.grid?.takeIf { it.isAttached }?.positionInWindow()?.y ?: return@collect
                val far = farFrom(places = places, top = top, screen = window.toFloat(), wasFar = mover.far)
                // What glides away is still seen: until it has arrived, Tiles are only added.
                mover.far = if (look.isMoving) mover.far.without(places.rects.keys - far) else far
            }
        }
    }
}

/** What decides which Tiles are far. The end of a movement is a look of its own. */
private data class Look(val places: GridPlaces, val step: Int, val isMoving: Boolean)

private fun Set<String>.without(near: Set<String>): Set<String> = if (none { it in near }) this else this - near

/** The Tiles of [places] that are far from a [screen] whose grid starts at [top]. */
internal fun farFrom(places: GridPlaces, top: Float, screen: Float, wasFar: Set<String>): Set<String> {
    val far = places.rects.filter { (key, rect) ->
        val room = screen * if (key in wasFar) NEAR_SCREENS else FAR_SCREENS
        key.isTile() && (rect.bottom + top < -room || rect.top + top > screen + room)
    }.keys
    return if (far == wasFar) wasFar else far
}

private fun String.isTile(): Boolean = startsWith("todo-") || startsWith("done-")
