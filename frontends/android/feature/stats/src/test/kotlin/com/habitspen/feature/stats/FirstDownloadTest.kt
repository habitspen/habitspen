package com.habitspen.feature.stats

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.core.ui.download.LocalSyncNews
import com.habitspen.core.ui.download.SyncNews
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private const val ROWS = 1234

/** Stats on a phone the account is still coming to (T-19). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class FirstDownloadTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var news by mutableStateOf(SyncNews(arrivingRows = ROWS))
    private val state = StatsUiState.Empty(through = LocalDate.of(2026, 12, 25))
    private val actions = StatsActions({}, {}, {}, {})

    private val banner
        get() = rule.compose.onNodeWithContentDescription("Downloading your stats… 1,234 items loaded so far")

    @Test
    public fun `while the account arrives the tab says so, and afterwards it says it is empty`() {
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                CompositionLocalProvider(LocalSyncNews provides news) {
                    StatsContent(state = state, actions = actions, bottomInset = 0.dp)
                }
            }
        }

        banner.assertIsDisplayed()
        rule.compose.onNodeWithText("Nothing to show yet").assertDoesNotExist()

        news = SyncNews()

        banner.assertDoesNotExist()
        rule.compose.onNodeWithText("Nothing to show yet").assertIsDisplayed()
    }

    @Test
    public fun `how it looks while it arrives`() {
        rule.capture(name = "e5_stats_arriving", motionLevel = MotionLevel.NONE) {
            CompositionLocalProvider(LocalSyncNews provides news) {
                StatsContent(state = state, actions = actions, bottomInset = 0.dp)
            }
        }
    }
}
