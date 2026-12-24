package com.habitspen.core.ui.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

/** The mood of an entry as a small pill. */
@Composable
public fun MoodChip(mood: Mood, modifier: Modifier = Modifier) {
    val look = moodLook(mood, HpTheme.colors.isDark)
    BasicText(
        text = moodName(mood),
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .background(color = look.tint, shape = CircleShape)
            .padding(horizontal = 12.dp, vertical = 5.dp),
        style = HpType.body(sizeSp = 14f, weight = FontWeight.Bold, color = look.text),
    )
}
