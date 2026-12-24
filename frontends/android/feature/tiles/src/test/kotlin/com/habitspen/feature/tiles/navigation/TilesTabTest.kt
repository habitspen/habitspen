package com.habitspen.feature.tiles.navigation

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Room for the first frame on a busy computer. */
private const val PATIENCE_MS = 10_000L
private const val REORDER = "Reorder habits"

/** What the Tiles tab tells the Home shell: while Reorder is on, and how Back ends it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TilesTabTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var leave: (() -> Unit)? = null

    @Test
    public fun reorderIsReportedWithWhatEndsIt(): Unit = runTest {
        editors(this) {
            addHabit("Read")
            addHabit("Run")
            val factory = tilesViewModelFactory(store = store, clock = clock)
            val links = TilesLinks({}, {}, {}, {}, {}, {}, onMode = { leave = it })
            rule.compose.setContent {
                HpTheme { TilesTab(factory = factory, links = links, isShown = true, bottomInset = 0.dp) }
            }
            waitFor { rule.compose.onAllNodes(hasContentDescription(REORDER)).fetchSemanticsNodes().isNotEmpty() }
            assertEquals(null, leave)

            rule.compose.onNodeWithContentDescription(REORDER).performClick()
            waitFor { leave != null }

            rule.compose.runOnIdle { leave?.invoke() }
            waitFor { leave == null }
            rule.compose.onNodeWithContentDescription(REORDER).assertExists()
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        rule.compose.waitUntil(timeoutMillis = PATIENCE_MS, condition = condition)
    }
}
