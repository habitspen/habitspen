package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.habitspen.core.data.Snapshot
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.download.SyncNews
import com.habitspen.feature.tiles.editors
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val ROWS = 1234

private fun nothingSnapshot(): Snapshot {
    var nothing: Snapshot? = null
    runTest { editors(this) { nothing = snapshot() } }
    return checkNotNull(nothing)
}

/** Tiles on a phone the account is still coming to (T-19). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class FirstDownloadTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var news by mutableStateOf(SyncNews(arrivingRows = ROWS))
    private val state = tilesContent(snapshot = nothingSnapshot(), today = DAY, minute = NOON)
    private val actions = TilesActions({}, {}, {}, {}, {}, {})

    private val banner
        get() = rule.compose.onNodeWithContentDescription("Downloading your data… 1,234 items loaded so far")

    @Test
    public fun `while the account arrives the tab says so, and afterwards it says it is empty`() {
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                CompositionLocalProvider(LocalSyncNews provides news) {
                    TilesContent(state = state, onEvent = {}, actions = actions, bottomInset = 0.dp)
                }
            }
        }

        banner.assertIsDisplayed()
        rule.compose.onNodeWithText("No habits yet").assertDoesNotExist()

        news = SyncNews()

        banner.assertDoesNotExist()
        rule.compose.onNodeWithText("No habits yet").assertIsDisplayed()
    }

    @Test
    public fun `how it looks while it arrives`() {
        rule.capture(name = "e5_tiles_arriving", motionLevel = MotionLevel.NONE) {
            CompositionLocalProvider(LocalSyncNews provides news) {
                TilesContent(state = state, onEvent = {}, actions = actions, bottomInset = 0.dp)
            }
        }
    }
}
