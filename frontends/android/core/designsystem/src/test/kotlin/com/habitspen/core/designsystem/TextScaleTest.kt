package com.habitspen.core.designsystem

import android.os.Build
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.controls.HpDiscardCard
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** Large text grows as in today's app: evenly before Android 14, along Android's curve from there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TextScaleTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `before Android 14 a heading grows as much as small text, also in a dialog`() {
        onAndroid(sdk = Build.VERSION_CODES.S) {
            showAtTwiceTheSize()

            // One line of 40 sp at twice the size, and of the dialog's 19 sp.
            assertTrue(heightOf("Tiles.") > 80.dp)
            assertTrue(heightOf("Discard unsaved changes?") > 40.dp)
        }
    }

    @Test
    public fun `from Android 14 the phone's own curve grows a heading less`() {
        showAtTwiceTheSize()

        assertTrue(heightOf("Tiles.") < 60.dp)
    }

    private fun showAtTwiceTheSize() {
        RuntimeEnvironment.setFontScale(2f)
        compose.setContent {
            HpTheme {
                HpPageTitle(title = "Tiles.")
                HpDiscardCard(body = "Not saved yet.", onKeepEditing = {}, onDiscard = {})
            }
        }
    }

    private fun heightOf(shown: String): Dp {
        val bounds = compose.onNodeWithText(shown, useUnmergedTree = true).getUnclippedBoundsInRoot()
        return bounds.bottom - bounds.top
    }

    private fun onAndroid(sdk: Int, check: () -> Unit) {
        val real = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", sdk)
        try {
            check()
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", real)
        }
    }
}
