package com.habitspen.app.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * E-06, stage-b.md §5.1. An editor opened as a navigation entry slides in over its page and slides
 * out again when it is taken off the back stack, however that happens.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class SheetSceneTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun sheetEntrySlidesInAndOutAndCanBeOpenedAgain() {
        val backStack = mutableStateListOf<Any>("home")
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                NavDisplay(
                    backStack = backStack,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    sceneStrategies = listOf(remember { SheetSceneStrategy<Any>() }),
                    entryProvider = entryProvider {
                        entry("home") { Box(modifier = Modifier.fillMaxSize().testTag("home")) }
                        entry("editor", metadata = SheetSceneStrategy.sheetMetadata()) {
                            Box(modifier = Modifier.fillMaxWidth().height(300.dp).testTag("editor"))
                        }
                    },
                )
            }
        }
        composeRule.waitForIdle()

        repeat(2) {
            composeRule.mainClock.autoAdvance = false
            change { backStack.add("editor") }
            repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
            val opening = editorTop()
            composeRule.mainClock.advanceTimeBy(600L)
            val open = editorTop()
            assertTrue("slides in: $opening then $open", opening > open + 40f)
            composeRule.onNodeWithTag("home").assertExists()

            change { backStack.removeAt(backStack.lastIndex) }
            repeat(3) { composeRule.mainClock.advanceTimeByFrame() }
            composeRule.mainClock.advanceTimeBy(130L)
            assertTrue("slides out: ${editorTop()} from $open", editorTop() > open + 20f)

            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("editor").assertDoesNotExist()
        }
    }

    private fun change(block: () -> Unit) {
        composeRule.runOnUiThread(block)
        Snapshot.sendApplyNotifications()
    }

    private fun editorTop(): Float = composeRule.onNodeWithTag("editor").getUnclippedBoundsInRoot().top.value
}
