package com.habitspen.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.ThemeId

private const val DONE_WASH_LIGHT = 0.12f
private const val DONE_INK_LIGHT = 0.05f
private const val DONE_WASH_DARK = 0.18f
private const val DONE_WASH_BLACK = 0.17f
private const val DONE_WASH_GLASS = 0.19f

/**
 * One of the nine Habits Pen habit/routine colours with dual Light and Dark tones
 * (`HpPaletteEntry` in `hp_theme.dart`).
 */
@Immutable
public data class HabitColor(
    /** Palette colour key. */
    val palette: PaletteColor,
    /** Active tone (`light` on Light, `dark` on Dark/Black/Glass). */
    val color: Color,
    /** Light-mode tone (`light`). */
    val light: Color,
    /** Dark/Black/Glass tone (`dark`). */
    val dark: Color,
    /** Soft surface wash (`tint` in Light; 16% of [dark] on Dark themes). */
    val tint: Color,
    /** Readable foreground on [tint] (`deep`, ≥ 4.5:1). */
    val deep: Color,
) {
    /** Active colour for the given [isDark] brightness. */
    public fun resolve(isDark: Boolean): Color = if (isDark) dark else light

    /** Returns the dark-theme variant whose [tint] is [dark] at 16% opacity (`forDark`). */
    public fun forDark(): HabitColor = copy(
        color = dark,
        tint = dark.copy(alpha = 0.16f),
        deep = dark,
    )
}

/**
 * The nine habit and routine colours plus journal mood colours (`hpPalette`, `hpMoodColor` in
 * `hp_theme.dart`).
 */
public object HabitColors {

    /** All nine palette entries in picker order (`hpPalette`). */
    public val all: List<HabitColor> = listOf(
        HabitColor(
            palette = PaletteColor.BLUE,
            color = Color(0xFF1D4ED8),
            light = Color(0xFF1D4ED8),
            dark = Color(0xFF60A5FA),
            tint = Color(0xFFD6DFF8),
            deep = Color(0xFF1E40AF),
        ),
        HabitColor(
            palette = PaletteColor.ORANGE,
            color = Color(0xFFC2410C),
            light = Color(0xFFC2410C),
            dark = Color(0xFFFB923C),
            tint = Color(0xFFF4DDD3),
            deep = Color(0xFF9A3412),
        ),
        HabitColor(
            palette = PaletteColor.AQUA,
            color = Color(0xFF0E7490),
            light = Color(0xFF0E7490),
            dark = Color(0xFF22D3EE),
            tint = Color(0xFFD4E6EB),
            deep = Color(0xFF155E75),
        ),
        HabitColor(
            palette = PaletteColor.YELLOW,
            color = Color(0xFFB45309),
            light = Color(0xFFB45309),
            dark = Color(0xFFFBBF24),
            tint = Color(0xFFF2E6C9),
            deep = Color(0xFF854D0E),
        ),
        HabitColor(
            palette = PaletteColor.MAGENTA,
            color = Color(0xFFBE185D),
            light = Color(0xFFBE185D),
            dark = Color(0xFFF472B6),
            tint = Color(0xFFF3D5E2),
            deep = Color(0xFF9D174D),
        ),
        HabitColor(
            palette = PaletteColor.GREEN,
            color = Color(0xFF15803D),
            light = Color(0xFF15803D),
            dark = Color(0xFF4ADE80),
            tint = Color(0xFFD5E8DC),
            deep = Color(0xFF166534),
        ),
        HabitColor(
            palette = PaletteColor.VIOLET,
            color = Color(0xFF7C3AED),
            light = Color(0xFF7C3AED),
            dark = Color(0xFFA78BFA),
            tint = Color(0xFFE5D8F8),
            deep = Color(0xFF5B21B6),
        ),
        HabitColor(
            palette = PaletteColor.RED,
            color = Color(0xFF9F1239),
            light = Color(0xFF9F1239),
            dark = Color(0xFFFB7185),
            tint = Color(0xFFF2D4DA),
            deep = Color(0xFF881337),
        ),
        HabitColor(
            palette = PaletteColor.GRAY,
            color = Color(0xFF52525B),
            light = Color(0xFF52525B),
            dark = Color(0xFFA1A1AA),
            tint = Color(0xFFE4E4E7),
            deep = Color(0xFF404040),
        ),
    )

    private val byPalette: Map<PaletteColor, HabitColor> = all.associateBy { it.palette }

    /** Resolves a [PaletteColor] for Light or Dark theme. */
    public fun forPalette(palette: PaletteColor, isDark: Boolean = false): HabitColor {
        val entry = checkNotNull(byPalette[palette]) { "Missing HabitColor for $palette" }
        return if (isDark) entry.forDark() else entry
    }

    /** Resolves a habit's [ColorKey] (including legacy aliases) for Light or Dark theme (`hpHabitColor`). */
    public fun forHabit(color: ColorKey, isDark: Boolean = false): HabitColor =
        forPalette(color.palette, isDark = isDark)

    /** Resolves a routine's [ColorKey] for Light or Dark theme (`hpRoutineColor`). */
    public fun forRoutine(color: ColorKey, isDark: Boolean = false): HabitColor =
        forPalette(color.palette, isDark = isDark)

    /** Journal mood accent colour (`hpMoodColor`). */
    public fun moodColor(mood: Mood): Color = when (mood) {
        Mood.GREAT -> Color(0xFF15803D)
        Mood.GOOD -> Color(0xFF0E7490)
        Mood.OKAY -> Color(0xFFA16207)
        Mood.LOW -> Color(0xFF6D28D9)
        Mood.ROUGH -> Color(0xFFB91C1C)
    }

    /** 15% mood chip background wash (`hpMoodFillColor`). */
    public fun moodFillColor(mood: Mood): Color = moodColor(mood).copy(alpha = 0.15f)

    /** Readable mood chip text (`hpMoodTextColor`). */
    public fun moodTextColor(mood: Mood, isDark: Boolean): Color {
        val base = moodColor(mood)
        return if (isDark) colorMix(foreground = base, percent = 55f, background = HpColors.PureWhite) else base
    }

    /**
     * A mood's name on its own wash: darker than the bar in light themes, so that it can be read
     * (`hpMoodStyles` in `journal_mood.dart`).
     */
    public fun moodChipTextColor(mood: Mood, isDark: Boolean): Color = if (isDark) {
        moodTextColor(mood, isDark = true)
    } else {
        when (mood) {
            Mood.GREAT -> Color(0xFF166534)
            Mood.GOOD -> Color(0xFF155E75)
            Mood.OKAY -> Color(0xFF854D0E)
            Mood.LOW -> Color(0xFF5B21B6)
            Mood.ROUGH -> Color(0xFF991B1B)
        }
    }

    /** sRGB colour mix matching CSS `color-mix(in srgb, fg percent%, bg)` (`hpColorMix`). */
    public fun colorMix(foreground: Color, percent: Float, background: Color): Color = mixColors(
        start = background,
        stop = foreground,
        fraction = (percent / 100f).coerceIn(minimumValue = 0f, maximumValue = 1f),
    )

    /** A finished Routine's row: its colour washed into each theme's surface (`habits_screen.dart`). */
    public fun doneRowColor(color: Color, theme: HpColors): Color = when (theme.id) {
        ThemeId.LIGHT -> mixColors(
            start = mixColors(start = theme.card, stop = color, fraction = DONE_WASH_LIGHT),
            stop = Color(0xFF18181B),
            fraction = DONE_INK_LIGHT,
        )

        ThemeId.DARK -> mixColors(start = Color(0xFF121215), stop = color, fraction = DONE_WASH_DARK)

        ThemeId.BLACK -> mixColors(start = Color(0xFF0A0A0D), stop = color, fraction = DONE_WASH_BLACK)

        ThemeId.GLASS -> mixColors(start = Color(0x3608080E), stop = color, fraction = DONE_WASH_GLASS)
    }

    /** The quiet second line on a [doneRowColor] row; darker in Light to stay readable. */
    public fun doneRowMuted(theme: HpColors): Color = if (theme.isDark) theme.muted else Color(0xFF3F3F46)
}
