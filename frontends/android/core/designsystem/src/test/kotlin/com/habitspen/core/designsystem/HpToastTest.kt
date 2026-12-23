package com.habitspen.core.designsystem

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.habitspen.core.designsystem.controls.HpToastHost
import com.habitspen.core.designsystem.controls.HpToastState
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * SH-11. Verifies how a toast leaves and that TalkBack hears it (`stage-b.md §5.2`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HpToastTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun toastFadesOutWithItsTextInsteadOfVanishing() {
        val state = HpToastState()
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) { HpToastHost(state = state, hasBottomBar = true) }
        }
        state.show(text = "Saved")
        composeRule.waitForIdle()
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
            .assertExists()

        composeRule.mainClock.autoAdvance = false
        state.dismiss()
        Snapshot.sendApplyNotifications()
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNodeWithText("Saved").assertExists("the text must stay while the toast fades")

        composeRule.mainClock.advanceTimeBy(600L)
        composeRule.onNodeWithText("Saved").assertDoesNotExist()
    }

    @Test
    public fun aLeavingToastCannotRunItsActionTwice() {
        val state = HpToastState()
        var undone = 0
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) { HpToastHost(state = state, hasBottomBar = true) }
        }
        state.show(text = "Archived", actionLabel = "Undo", onAction = { undone++ })
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        composeRule.onNodeWithText("Undo").performClick()
        repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.mainClock.advanceTimeByFrame()
        assertEquals(1, undone)
    }
}
