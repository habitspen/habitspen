package com.habitspen.feature.tiles.routine

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Only as high as one card, so that a cut name is a large part of the picture. */
private const val ONE_CARD = 100

/** Half the editor's width on a 360 dp phone. */
private const val CARD_WIDTH = 155

/** The vibrations to choose from in a Routine's editor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
public class RoutineVibrationTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = ONE_CARD)

    /** At twice the text size the long names are shown whole, smaller if need be, as in Fapp. */
    @Test
    public fun namesAtLargeText() {
        rule.capture(name = "d2_routine_vibrations_2x", fontScale = 2f) {
            Row {
                for (vibration in listOf(RoutineVibration.HEARTBEAT, RoutineVibration.LONG_WAVE)) {
                    VibrationTile(
                        vibration = vibration,
                        selected = false,
                        onSelect = {},
                        modifier = Modifier.width(CARD_WIDTH.dp),
                    )
                }
            }
        }
    }
}
