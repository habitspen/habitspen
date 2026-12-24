package com.habitspen.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * What the sheet holding a screen may do when it is swiped down, its scrim is tapped or Back is
 * pressed. The app gives each sheet one and reads it; the screen inside sets it with [GuardSheet].
 */
@Stable
public class SheetGuard {
    /** False while the screen holds something that closing would lose. */
    public var canClose: Boolean by mutableStateOf(true)
        internal set

    /** Runs when a close was refused. */
    public var onCloseBlocked: () -> Unit = {}
        internal set
}

/**
 * Set to true in the Navigation 3 metadata of a sheet that draws its own header at the very top: the
 * app then leaves the grab bar away.
 */
public const val TALL_SHEET_METADATA: String = "habitspen.sheet.tall"

/** The guard of the sheet around a screen, or null outside a sheet. */
public val LocalSheetGuard: ProvidableCompositionLocal<SheetGuard?> =
    staticCompositionLocalOf { null }

/**
 * Keeps the sheet around this screen open while [canClose] is false and calls [onCloseBlocked] when
 * someone tries to close it anyway (stage-b.md §5.1, E-06).
 */
@Composable
public fun GuardSheet(canClose: Boolean, onCloseBlocked: () -> Unit) {
    val guard = LocalSheetGuard.current ?: return
    val latest by rememberUpdatedState(onCloseBlocked)
    SideEffect {
        guard.canClose = canClose
        guard.onCloseBlocked = { latest() }
    }
    DisposableEffect(guard) {
        onDispose {
            guard.canClose = true
            guard.onCloseBlocked = {}
        }
    }
}
