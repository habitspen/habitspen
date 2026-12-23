package com.habitspen.app.shell

import androidx.annotation.StringRes
import com.habitspen.app.R
import com.habitspen.core.designsystem.icons.HpHabitIcons
import com.habitspen.core.designsystem.icons.HpIconName
import com.habitspen.core.designsystem.icons.HpUiIcons

/**
 * The five top-level tabs of Habits Pen in bar order (`stage-b.md §7`).
 */
public enum class HomeTab(
    /** Label string resource for the bar and tab heading. */
    @StringRes public val labelRes: Int,
    /** Vector icon displayed in the floating bottom bar. */
    public val icon: HpIconName,
    /** Per-tab icon micro-animation duration in milliseconds (620 ms or 880 ms for Settings). */
    public val iconMotionMs: Int,
) {
    /** Today tab (index 0). */
    TODAY(labelRes = R.string.app_tab_today, icon = HpUiIcons.TODAY, iconMotionMs = 620),

    /** Tiles tab (index 1). */
    TILES(labelRes = R.string.app_tab_tiles, icon = HpUiIcons.TILES, iconMotionMs = 620),

    /** Journal tab (index 2). */
    JOURNAL(labelRes = R.string.app_tab_journal, icon = HpHabitIcons.JOURNAL, iconMotionMs = 620),

    /** Stats tab (index 3). */
    STATS(labelRes = R.string.app_tab_stats, icon = HpUiIcons.STATS, iconMotionMs = 620),

    /** Settings tab (index 4). */
    SETTINGS(labelRes = R.string.app_tab_settings, icon = HpUiIcons.SETTINGS, iconMotionMs = 880),
}
