package com.habitspen.core.ui.tile

import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.domain.scoring.isComplete
import com.habitspen.core.domain.scoring.tileStreak
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey

/** What a habit's Tile shows on one day (`TodayHabitTile` in `today_view.dart`). */
@Immutable
public data class HabitTileState(
    /** The habit. */
    val id: HabitId,
    /** Its name. */
    val name: String,
    /** How it is logged. */
    val kind: HabitKind,
    /** Its colour. */
    val color: ColorKey,
    /** Its icon. */
    val icon: IconKey,
    /** True for a Tile across the whole width. */
    val wide: Boolean,
    /** What is logged on the day, or null. */
    val value: Int?,
    /** The flame and its number on the day. */
    val streak: TileStreak,
    /** The streak up to the day before, for the flame while the percentage is dragged. */
    val streakBefore: Int,
) {
    /** The habit is at 100% on the day. */
    val complete: Boolean get() = isComplete(value)

    /** The flame as it would be with [percent] logged. */
    internal fun streakAt(percent: Int): TileStreak =
        tileStreak(kind = kind, streakBefore = streakBefore, value = percent.takeIf { it > 0 })
}

/** What touching a Tile does. One set serves every Tile, so a new state never means new actions. */
@Immutable
public class HabitTileActions(
    /** The icon: opens the habit. Without it the icon is only a picture. */
    public val onOpen: ((HabitId) -> Unit)? = null,
    /** The circle of a check-off habit. */
    public val onTick: (HabitId) -> Unit = {},
    /** The percentage bar, or a half of the Clean and Slip switch. */
    public val onSetValue: (HabitId, Int) -> Unit = { _, _ -> },
)

/** What Welcome's preview changes about the circle of a Tile. */
@Immutable
public data class TileTickLook(
    /** On the circle itself: what is drawn under it, or where it is. */
    val modifier: Modifier = Modifier,
    /** What TalkBack says instead of the habit's name. */
    val spoken: String? = null,
    /** How small it gets under the finger. */
    val pressedScale: Float = 0.92f,
    /** It looks pressed without a finger. */
    val isHeld: Boolean = false,
) {
    /** Holds the circle as it is on Today. */
    public companion object {
        /** The circle as it is on Today. */
        public val Plain: TileTickLook = TileTickLook()
    }
}

/** How a Tile behaves. */
public enum class TileMode {
    /** It can be ticked and opened. */
    LIVE,

    /** A day that is still to come: it can only be opened. */
    PREVIEW,

    /** Edit layout: nothing on it answers. */
    EDITING,

    /** A picture of a Tile that is moving away. */
    GHOST,
}
