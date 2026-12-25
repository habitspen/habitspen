package com.habitspen.core.designsystem.controls

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf

/**
 * True while the whole app is covered, as by the lock page. Everything drawn in the app's own
 * window lies below the cover anyway; a `Dialog` or a `Popup` is a window of its own, above it, so
 * each of them asks this and draws nothing while it is true (stage-d.md §4.5).
 */
public val LocalHpCovered: ProvidableCompositionLocal<Boolean> = compositionLocalOf { false }
