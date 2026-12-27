package com.habitspen.core.ui.journal

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.Mood
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today's app draws an entry's mood large, and smaller and in the mood's own colour elsewhere. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class MoodChipTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the chips of Stats and of a habit's page are the smaller ones`() {
        compose.setContent {
            HpTheme {
                Column {
                    for (place in MoodChipPlace.entries) {
                        MoodChip(mood = Mood.GREAT, place = place, modifier = Modifier.testTag(place.name))
                    }
                }
            }
        }

        // A line of 14 is 20 high; the chip adds its padding above and below.
        assertEquals(30f, height(MoodChipPlace.ENTRY), 0.6f)
        assertEquals(26f, height(MoodChipPlace.STATS), 0.6f)
        assertEquals(24f, height(MoodChipPlace.HABIT_PAGE), 0.6f)
        assertEquals(HabitColors.moodChipTextColor(Mood.GREAT, isDark = false), colour(MoodChipPlace.ENTRY))
        assertEquals(HabitColors.moodColor(Mood.GREAT), colour(MoodChipPlace.STATS))
        assertEquals(HabitColors.moodColor(Mood.GREAT), colour(MoodChipPlace.HABIT_PAGE))
    }

    private fun height(place: MoodChipPlace): Float {
        val bounds = compose.onNodeWithTag(place.name).getUnclippedBoundsInRoot()
        return (bounds.bottom - bounds.top).value
    }

    private fun colour(place: MoodChipPlace): Any {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithTag(place.name)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }
}
