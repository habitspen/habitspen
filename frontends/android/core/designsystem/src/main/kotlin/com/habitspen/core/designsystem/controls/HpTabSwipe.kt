package com.habitspen.core.designsystem.controls

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The tabs' sideways swipe, for a row inside a tab that has run out of its own pages and hands the
 * rest of the drag on (`HpTabSwipeScope` in `hp_theme.dart`).
 */
public class HpTabSwipe(
    /** Whether the tabs may be swiped now; they may not while a part such as Edit layout is open. */
    public val isEnabled: () -> Boolean,
    /** The finger takes hold of the tabs. */
    public val start: () -> Unit,
    /** Moves the tabs with the finger; `dxPx` is negative towards the next tab. */
    public val dragBy: (dxPx: Float) -> Unit,
    /** The finger let go at `velocityPx`; the tabs turn or come back. */
    public val end: (velocityPx: Float) -> Unit,
)

/** The Home shell's tabs; none outside it. */
public val LocalHpTabSwipe: ProvidableCompositionLocal<HpTabSwipe?> = staticCompositionLocalOf { null }
