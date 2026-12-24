package com.habitspen.app.shell

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.habitspen.core.designsystem.controls.HpSheet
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

private const val CAMERA_DP = 30
private const val BUTTONS_DP = 48
private const val DENSITY = 2

/** A phone on its side: the camera on the left, Android's own buttons on the right. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w640dp-h360dp-land-xhdpi")
public class SideInsetsTest {

    @get:Rule
    public val composeRule = createComposeRule()

    private var view: View? = null

    private fun turnPhone() {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, BUTTONS_DP * DENSITY, 0))
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(CAMERA_DP * DENSITY, 0, 0, 0))
            .build()
        composeRule.runOnIdle { ViewCompat.dispatchApplyWindowInsets(checkNotNull(view).rootView, insets) }
        composeRule.waitForIdle()
    }

    private fun assertClear(tag: String) {
        val bounds = composeRule.onNodeWithTag(tag).getUnclippedBoundsInRoot()
        assertEquals("$tag starts beside the camera", CAMERA_DP.toFloat(), bounds.left.value, 1f)
        assertEquals("$tag ends before the buttons", 640f - BUTTONS_DP, bounds.right.value, 1f)
    }

    @Test
    public fun tabsAndTheBarStayBesideTheCameraAndTheButtons() {
        composeRule.setContent {
            view = LocalView.current
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HomeShell { tab, _ -> Box(modifier = Modifier.fillMaxSize().testTag("tab-${tab.name}")) }
            }
        }
        turnPhone()

        assertClear("tab-TODAY")
        val bar = SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Settings, tab 5 of 5"))
        val last = composeRule.onNode(bar).getUnclippedBoundsInRoot()
        assertTrue("the bar ends before the buttons: ${last.right}", last.right < (640 - BUTTONS_DP).dp)
    }

    @Test
    public fun aSheetsContentStaysBesideThemWhileItsShadeFillsTheScreen() {
        composeRule.setContent {
            view = LocalView.current
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}) {
                    Box(modifier = Modifier.fillMaxWidth().height(80.dp).testTag("sheet")) { BasicText(text = "Name") }
                }
            }
        }
        turnPhone()

        assertClear("sheet")
        val shade = composeRule.onNodeWithContentDescription("Close").getUnclippedBoundsInRoot()
        assertEquals(640f, (shade.right - shade.left).value, 1f)
    }
}
