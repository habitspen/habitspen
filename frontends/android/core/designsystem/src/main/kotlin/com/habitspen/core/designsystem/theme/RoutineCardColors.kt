package com.habitspen.core.designsystem.theme

import androidx.compose.ui.graphics.Color
import com.habitspen.core.model.ThemeId

private const val WASH = 0.13f
private const val DONE_WASH_LIGHT = 0.19f
private const val DONE_INK_LIGHT = 0.06f

/** The colours of a Routine card on Today. */
public object RoutineCardColors {
    /** The ground of a Routine card on Today, [done] or not (`_RoutineSnapCard`). */
    public fun ground(color: Color, theme: HpColors, done: Boolean): Color = when {
        !done -> mixColors(start = theme.headerSurface, stop = color, fraction = WASH)

        theme.id == ThemeId.LIGHT -> mixColors(
            start = mixColors(start = theme.headerSurface, stop = color, fraction = DONE_WASH_LIGHT),
            stop = Color(0xFF18181B),
            fraction = DONE_INK_LIGHT,
        )

        else -> HabitColors.doneRowColor(color = color, theme = theme)
    }

    /** Quiet text on a [ground] card; darker than usual in Light to stay readable. */
    public fun muted(theme: HpColors, done: Boolean): Color = when {
        theme.isDark -> theme.muted
        done -> Color(0xFF3F3F46)
        else -> Color(0xFF52525B)
    }

    /** The text of the *Done* pill on a Routine card. */
    public fun doneText(color: Color, theme: HpColors): Color = if (theme.isDark) color else Color(0xFF27272A)
}
