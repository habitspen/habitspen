package com.habitspen.feature.tiles.editor

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today's app's editors stand on 92 percent of the screen, the grab handle counted in. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class EditorSheetHeightTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `an editor's sheet is as high as in today's app`() {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HpSheet(visible = true, onDismiss = {}) {
                    EditorSheet(
                        title = "New habit",
                        saveLabel = "Add",
                        canSave = false,
                        onSave = {},
                        onCancel = {},
                        modifier = Modifier.testTag("body"),
                    ) {}
                }
            }
        }

        // Under the handle's 15, which are part of the 92 percent.
        val body = compose.onNodeWithTag("body").getUnclippedBoundsInRoot()
        assertEquals(640f - 0.92f * 640f + 15f, body.top.value, 0.6f)
    }
}
