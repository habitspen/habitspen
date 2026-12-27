package com.habitspen.core.designsystem.controls

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.IntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

private const val FITTED_SHARE = 0.85f

/** What the bodies inside a sheet tell it about themselves. */
internal class SheetAsks(
    /** What the grab handle takes above the content, in pixels; 0 without one. */
    val handle: Int,
) {
    /** How many long lists keep clear of the system's buttons themselves. */
    var lists: Int by mutableIntStateOf(0)

    /** How many bodies set their own height (`HpTallSheet`). */
    var tall: Int by mutableIntStateOf(0)

    private val measured = mutableIntStateOf(0)

    /** How high the sheet stands under its grab handle, in pixels. */
    val height: IntState get() = measured

    fun stands(pixels: Int) {
        measured.intValue = pixels
    }
}

/** The height of the sheet around a question card, for the card's veil; null outside a sheet. */
internal val LocalSheetHeight = staticCompositionLocalOf<IntState?> { null }

internal val LocalSheetAsks = staticCompositionLocalOf<SheetAsks?> { null }

/** Today's app stops a sheet that fits its content at [FITTED_SHARE] of the whole screen. */
@Composable
internal fun Modifier.fittedSheetCap(asks: SheetAsks): Modifier {
    val statusBar = WindowInsets.statusBars
    val keyboard = WindowInsets.ime
    return layout { measurable, constraints ->
        // The keyboard's room is added: the sheet stands on the keyboard, as high as it would be.
        val cap = ((constraints.maxHeight + statusBar.getTop(this)) * FITTED_SHARE).roundToInt() +
            keyboard.getBottom(this)
        val max = if (asks.tall == 0) minOf(a = cap, b = constraints.maxHeight) else constraints.maxHeight
        val placeable = measurable.measure(constraints.copy(maxHeight = max))
        layout(width = placeable.width, height = placeable.height) { placeable.place(x = 0, y = 0) }
    }
}

/**
 * For a sheet's long list, after its scrolling: the list then runs under the system's buttons to the
 * screen's edge and its end stays above them, as in today's app. A page with sheets of its own over
 * it takes it too, so that those reach the edge.
 */
@Composable
public fun Modifier.hpSheetListEnd(): Modifier {
    val asks = LocalSheetAsks.current
    DisposableEffect(asks) {
        if (asks != null) asks.lists++
        onDispose { if (asks != null) asks.lists-- }
    }
    return windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
}

/**
 * The body of a sheet that takes [share] of the screen, as today's app counts it: of the whole
 * screen, not of what is left under the status bar, and with the grab handle counted in. The sheet's
 * own limit still holds.
 */
@Composable
public fun HpTallSheet(share: Float, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val statusBar = WindowInsets.statusBars
    val asks = LocalSheetAsks.current
    DisposableEffect(asks) {
        if (asks != null) asks.tall++
        onDispose { if (asks != null) asks.tall-- }
    }
    Box(
        modifier = modifier.fillMaxWidth().layout { measurable, constraints ->
            val handle = asks?.handle ?: 0
            val wanted = ((constraints.maxHeight + statusBar.getTop(this) + handle) * share).roundToInt() - handle
            val height = minOf(a = wanted, b = constraints.maxHeight)
            val placeable = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
            layout(width = placeable.width, height = placeable.height) { placeable.place(x = 0, y = 0) }
        },
        content = content,
    )
}
