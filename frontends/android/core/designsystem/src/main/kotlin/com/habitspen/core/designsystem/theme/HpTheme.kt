package com.habitspen.core.designsystem.theme

import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.rememberHpHaptics
import com.habitspen.core.designsystem.motion.rememberHpMotion
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.ThemeId

/** Static composition local carrying the active [HpColors] tokens. */
public val LocalHpColors: ProvidableCompositionLocal<HpColors> = staticCompositionLocalOf { lightColors }

/** Static composition local carrying the active [HpMotion] level and animation specs. */
public val LocalHpMotion: ProvidableCompositionLocal<HpMotion> = staticCompositionLocalOf { HpMotion() }

/** Static composition local carrying the active [HpHaptics] dispatcher. */
public val LocalHpHaptics: ProvidableCompositionLocal<HpHaptics> =
    staticCompositionLocalOf { HpHaptics(enabled = false) {} }

/** Static composition local carrying whether perfect-day celebrations are enabled. */
public val LocalHpCelebrations: ProvidableCompositionLocal<Boolean> = staticCompositionLocalOf { true }

/**
 * Ambient accessor for Habits Pen design tokens, motion, haptics, and celebrations (stage-b.md §3).
 */
public object HpTheme {
    /** Active colour tokens for the current theme and accent. */
    public val colors: HpColors
        @Composable
        @ReadOnlyComposable
        get() = LocalHpColors.current

    /** Active motion policy and animation spec builders. */
    public val motion: HpMotion
        @Composable
        @ReadOnlyComposable
        get() = LocalHpMotion.current

    /** Active haptic feedback dispatcher. */
    public val haptics: HpHaptics
        @Composable
        @ReadOnlyComposable
        get() = LocalHpHaptics.current

    /** Whether perfect-day celebrations are enabled. */
    public val celebrations: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalHpCelebrations.current

    /** Whether the phone writes times in 24 hours. It follows the phone's setting while the app is open. */
    public val is24Hour: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalPhone24Hour.current ?: isPhone24HourFormat(LocalContext.current)
}

/**
 * Root theme wrapper providing [HpColors], [HpMotion], [HpHaptics], celebrations, and text
 * selection tint via static composition locals (stage-b.md §3).
 */
@Composable
public fun HpTheme(
    theme: ThemeId = ThemeId.LIGHT,
    accent: AccentId = AccentId.ORANGE,
    motion: HpMotion = rememberHpMotion(reduceMotion = false),
    haptics: HpHaptics = rememberHpHaptics(enabled = true),
    celebrations: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = remember(theme, accent) { hpColorsFor(theme = theme, accent = accent) }
    val selectionColors = remember(colors.accent, colors.isDark) {
        TextSelectionColors(
            handleColor = colors.accent,
            backgroundColor = colors.accent.copy(alpha = if (colors.isDark) 0.28f else 0.24f),
        )
    }
    CompositionLocalProvider(
        LocalHpColors provides colors,
        LocalHpMotion provides motion,
        LocalHpHaptics provides haptics,
        LocalHpCelebrations provides celebrations,
        // A theme inside another one uses what the outer one follows.
        LocalPhone24Hour provides (LocalPhone24Hour.current ?: rememberPhone24Hour()),
        LocalTextSelectionColors provides selectionColors,
        content = content,
    )
}
