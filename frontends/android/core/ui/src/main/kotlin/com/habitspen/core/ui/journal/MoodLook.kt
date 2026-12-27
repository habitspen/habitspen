package com.habitspen.core.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.model.Mood
import com.habitspen.core.ui.R

/** The three colours of a mood (Flutter `HpMoodStyle`). */
public data class MoodLook(
    /** The wash behind its name. */
    val tint: Color,
    /** Its name on that wash. */
    val text: Color,
    /** Its bar or dot. */
    val bar: Color,
)

/** How [mood] looks in a light or a dark theme. */
public fun moodLook(mood: Mood, isDark: Boolean): MoodLook = MoodLook(
    tint = HabitColors.moodFillColor(mood),
    text = HabitColors.moodChipTextColor(mood, isDark),
    bar = if (isDark) HabitColors.moodTextColor(mood, isDark = true) else HabitColors.moodColor(mood),
)

/** *Great*, *Good*, *Okay*, *Low* or *Rough*. */
@Composable
public fun moodName(mood: Mood): String = stringResource(
    when (mood) {
        Mood.GREAT -> R.string.ui_mood_great
        Mood.GOOD -> R.string.ui_mood_good
        Mood.OKAY -> R.string.ui_mood_okay
        Mood.LOW -> R.string.ui_mood_low
        Mood.ROUGH -> R.string.ui_mood_rough
    },
)

/**
 * Where a mood's chip stands; today's app draws each of the three its own way.
 *
 * @property sides the padding left and right of the word.
 * @property ends the padding above and below it.
 * @property corner how round the chip is; more than half its height makes a pill.
 */
public enum class MoodChipPlace(public val sides: Dp, public val ends: Dp, public val corner: Dp) {
    /** An open entry. */
    ENTRY(sides = 12.dp, ends = 5.dp, corner = 999.dp),

    /** The mood card of Stats. */
    STATS(sides = 10.dp, ends = 3.dp, corner = 12.dp),

    /** The entries on a habit's page. */
    HABIT_PAGE(sides = 9.dp, ends = 2.dp, corner = 10.dp),
}

/** The mood of an entry as a small pill. */
@Composable
public fun MoodChip(mood: Mood, modifier: Modifier = Modifier, place: MoodChipPlace = MoodChipPlace.ENTRY) {
    val isDark = HpTheme.colors.isDark
    val look = moodLook(mood, isDark)
    // Only an open entry writes the darker shade; the smaller chips write the mood's own colour.
    val words = if (place == MoodChipPlace.ENTRY) look.text else HabitColors.moodTextColor(mood, isDark)
    BasicText(
        text = moodName(mood),
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .background(color = look.tint, shape = RoundedCornerShape(place.corner))
            .padding(horizontal = place.sides, vertical = place.ends),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = words),
    )
}
