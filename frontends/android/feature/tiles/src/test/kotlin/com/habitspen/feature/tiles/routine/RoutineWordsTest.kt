package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.width
import com.habitspen.core.designsystem.theme.HabitColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.tiles.habit.RoutineChip
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today's app writes a Routine's days in its editor with a capital (`hpDaysText`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class RoutineWordsTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the days stand with a capital beside Rings on and under More options`() {
        compose.setContent {
            HpTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // Folded, it says them under its title; open, beside the heading.
                    for (open in listOf(false, true)) {
                        RoutineRingOptions(draft = RoutineDraft(), expanded = open, playing = null, onEvent = {})
                    }
                }
            }
        }

        // Beside the heading, and on the preset chip.
        assertEquals(2, compose.onAllNodesWithText("Every day", useUnmergedTree = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("Every day · Chime · Pulse", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    public fun `a Routine not yet joined has its plus on a disc of its own colour, as in today's app`() {
        val routine = Routine(id = RoutineId("evening"), name = "Evening", color = ColorKey.VIOLET)
        compose.setContent {
            HpTheme {
                RoutineChip(routine = routine, selected = false, onClick = {}, modifier = Modifier.testTag("chip"))
            }
        }

        val pixels = compose.onNodeWithTag("chip").captureToImage().toPixelMap()

        // 10 in from the chip's edge to the disc of 24; 3 into the disc is beside the plus.
        val dp = pixels.width / compose.onNodeWithTag("chip").getUnclippedBoundsInRoot().width.value
        val disc = pixels[(13 * dp).toInt(), pixels.height / 2]
        assertEquals(HabitColors.forRoutine(routine.color).tint, disc)
    }
}
