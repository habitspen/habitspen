package com.habitspen.core.designsystem

import android.view.View
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.controls.HpTallSheet
import com.habitspen.core.designsystem.controls.hpSheetListEnd
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * E-06. Verifies `HpSheet` guarded swipe, scrim tap, Back, and rebound behaviour (`stage-b.md §5.1`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HpSheetTest {

    @get:Rule
    public val composeRule = createComposeRule()

    @Test
    public fun guardedSwipeScrimAndBackCallOnCloseBlockedInsteadOfDismissing() {
        var dismissed = 0
        var blocked = 0
        var triggerBack: (() -> Unit)? = null
        composeRule.setContent {
            val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            triggerBack = { backDispatcher?.onBackPressed() }
            HpTheme {
                HpSheet(
                    visible = true,
                    canClose = false,
                    onDismiss = { dismissed++ },
                    onCloseBlocked = { blocked++ },
                ) {
                    Box(modifier = Modifier.testTag("sheet-body").fillMaxWidth().height(240.dp)) {
                        BasicText(text = "Unsaved editor")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        // Swipe down past threshold -> rebounds & calls onCloseBlocked, never dismisses.
        composeRule.onNodeWithTag("sheet-body").performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        assertEquals(0, dismissed)
        assertEquals(1, blocked)

        // Tap scrim -> same guard.
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
        assertEquals(0, dismissed)
        assertEquals(2, blocked)

        // System Back -> same guard.
        composeRule.runOnIdle { checkNotNull(triggerBack).invoke() }
        composeRule.waitForIdle()
        assertEquals(0, dismissed)
        assertEquals(3, blocked)
    }

    @Test
    public fun unguardedSwipeAndScrimDismissSheetCleanly() {
        var visible by mutableStateOf(true)
        var dismissed = 0
        var blocked = 0
        composeRule.setContent {
            HpTheme {
                HpSheet(
                    visible = visible,
                    canClose = true,
                    onDismiss = {
                        dismissed++
                        visible = false
                    },
                    onCloseBlocked = { blocked++ },
                ) {
                    Box(modifier = Modifier.testTag("sheet-body").fillMaxWidth().height(240.dp)) {
                        BasicText(text = "Clean sheet")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("sheet-body").performTouchInput { swipeDown() }
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
        assertEquals(0, blocked)
        composeRule.onNodeWithTag("sheet-body").assertDoesNotExist()
    }

    @Test
    public fun sheetThatIsVisibleFromItsFirstFrameStillSlidesIn() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.FULL)) {
                HpSheet(visible = true, onDismiss = {}) {
                    Box(modifier = Modifier.testTag("sheet-body").fillMaxWidth().height(300.dp))
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.mainClock.advanceTimeByFrame()
        val early = composeRule.onNodeWithTag("sheet-body").getUnclippedBoundsInRoot().top.value
        composeRule.mainClock.advanceTimeBy(400L)
        val settled = composeRule.onNodeWithTag("sheet-body").getUnclippedBoundsInRoot().top.value
        assertTrue("starts lower ($early) than it ends ($settled)", early > settled + 100f)
    }

    @Test
    public fun scrimTapDismissesWhenCanCloseIsTrue() {
        var visible by mutableStateOf(true)
        var dismissed = 0
        composeRule.setContent {
            HpTheme {
                HpSheet(
                    visible = visible,
                    canClose = true,
                    onDismiss = {
                        dismissed++
                        visible = false
                    },
                ) {
                    Box(modifier = Modifier.testTag("sheet-body").fillMaxWidth().height(200.dp)) {
                        BasicText(text = "Dismiss via scrim")
                    }
                }
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.waitForIdle()
        assertEquals(1, dismissed)
        composeRule.onNodeWithTag("sheet-body").assertDoesNotExist()
    }

    @Test
    public fun openingTakesTheCursorFromTheScreenBehindButAFieldInTheSheetCanAskForIt() {
        var visible by mutableStateOf(false)
        var asks by mutableStateOf(false)
        val behind = FocusRequester()
        composeRule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                BasicTextField(
                    state = rememberTextFieldState(),
                    modifier = Modifier.testTag("behind").focusRequester(behind),
                )
                HpSheet(visible = visible, onDismiss = {}) {
                    val inside = remember { FocusRequester() }
                    LaunchedEffect(Unit) { if (asks) inside.requestFocus() }
                    BasicTextField(
                        state = rememberTextFieldState(),
                        modifier = Modifier.testTag("inside").focusRequester(inside),
                    )
                }
            }
        }
        composeRule.runOnIdle { behind.requestFocus() }
        composeRule.onNodeWithTag("behind").assertIsFocused()

        visible = true
        composeRule.onNodeWithTag("behind").assertIsNotFocused()

        visible = false
        composeRule.waitForIdle()
        asks = true
        visible = true
        composeRule.onNodeWithTag("inside").assertIsFocused()
    }

    /**
     * A phone's status bar is 40 dp here; the grab bar above the content is 15 dp. Today's app stops a
     * sheet that fits its content at 85 percent of the screen.
     */
    @Test
    public fun aLongSheetStopsShortOfTheTopAndATallOneKeepsItsShareOfTheScreen() {
        var view: View? = null
        var tall by mutableStateOf(false)
        composeRule.setContent {
            view = LocalView.current
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}) {
                    if (tall) {
                        HpTallSheet(share = 0.5f, modifier = Modifier.testTag("sheet-body")) {}
                    } else {
                        Box(modifier = Modifier.testTag("sheet-body").fillMaxWidth().height(2000.dp))
                    }
                }
            }
        }
        composeRule.runOnIdle {
            val bar = Insets.of(0, 80, 0, 0)
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), bar).build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(view), insets)
        }
        composeRule.waitForIdle()
        val long = composeRule.onNodeWithTag("sheet-body").getUnclippedBoundsInRoot()
        assertEquals(640f - 0.85f * 640f + 15f, long.top.value, 0.6f)

        tall = true
        composeRule.waitForIdle()
        val half = composeRule.onNodeWithTag("sheet-body").getUnclippedBoundsInRoot()
        // Half of the whole screen, the grab bar counted in: of the screen, not of what is left.
        assertEquals(0.5f * 640f - 15f, (half.bottom - half.top).value, 0.6f)
    }

    /** Android's three buttons are 48 dp here. Today's app's long forms run under them and end above them. */
    @Test
    public fun aTallSheetsListRunsUnderTheSystemsButtonsAndEndsAboveThem() {
        var view: View? = null
        val scroll = ScrollState(0)
        composeRule.setContent {
            view = LocalView.current
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}, showHandle = false) {
                    HpTallSheet(share = 0.9f) {
                        Column(
                            modifier = Modifier.fillMaxSize().testTag("list").verticalScroll(scroll).hpSheetListEnd(),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth().height(2000.dp))
                            Box(modifier = Modifier.testTag("last").fillMaxWidth().height(40.dp))
                        }
                    }
                }
            }
        }
        composeRule.runOnIdle {
            val buttons = Insets.of(0, 0, 0, 96)
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.navigationBars(), buttons)
                .build()
            ViewCompat.dispatchApplyWindowInsets(checkNotNull(view), insets)
        }
        composeRule.waitForIdle()
        assertEquals(640f, composeRule.onNodeWithTag("list").getUnclippedBoundsInRoot().bottom.value, 0.6f)

        composeRule.runOnIdle { scroll.dispatchRawDelta(Float.MAX_VALUE) }
        composeRule.waitForIdle()
        assertEquals(592f, composeRule.onNodeWithTag("last").getUnclippedBoundsInRoot().bottom.value, 0.6f)
    }
}
