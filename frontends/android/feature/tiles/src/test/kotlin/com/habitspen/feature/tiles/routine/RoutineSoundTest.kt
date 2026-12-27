package com.habitspen.feature.tiles.routine

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Trying a Routine's sound and vibration in its editor (E-05, stage-d-reminders.md §5.2). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class RoutineSoundTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val events = mutableListOf<RoutineEditorEvent>()

    private fun show(playing: RoutineSound?) {
        val state = RoutineEditorState(
            ready = true,
            draft = RoutineDraft(name = "Evening"),
            moreOpen = true,
            playing = playing,
        )
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                RoutineEditorContent(state = state, onEvent = { events += it })
            }
        }
    }

    @Test
    public fun theRowPicksAndTheButtonOnlyPlays() {
        show(playing = null)

        rule.compose.onNodeWithContentDescription("Play Marimba").performScrollTo().performClick()
        rule.compose.onNode(hasContentDescription("Marimba", substring = true) and hasRadio).performClick()

        assertEquals(RoutineSound.MARIMBA, (events[0] as RoutineEditorEvent.TrySound).sound)
        assertEquals(RoutineSound.MARIMBA, (events[1] as RoutineEditorEvent.PickSound).sound)
        rule.compose.onAllNodesWithContentDescription("Play Silent").assertCountEquals(0)
    }

    @Test
    public fun whatPlaysCanBeStopped() {
        show(playing = RoutineSound.CHIME)

        rule.compose.onNodeWithContentDescription("Stop Chime").performScrollTo().performClick()

        assertEquals(RoutineSound.CHIME, (events.single() as RoutineEditorEvent.TrySound).sound)
    }

    @Test
    public fun soundsWhileOnePlays() {
        val state = RoutineEditorState(
            ready = true,
            draft = RoutineDraft(name = "Evening", sound = RoutineSound.CHIME, vibration = RoutineVibration.PULSE),
            playing = RoutineSound.CHIME,
        )
        rule.captureMatrix(baseName = "d2_routine_sounds") {
            RoutineRingOptions(draft = state.draft, expanded = true, playing = state.playing, onEvent = {})
        }
    }

    private companion object {
        val hasRadio = SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)
    }

    @Test
    public fun `a switch card's words stand inside its border, as in today's app`() {
        show(playing = null)

        val title = rule.compose.onNodeWithText("Start time", useUnmergedTree = true)

        // 20 to the sheet's edge, 16 inside the card, the icon and 12 beside it, 1 for the border.
        assertEquals(69f, title.getUnclippedBoundsInRoot().left.value, 0.1f)
    }
}
