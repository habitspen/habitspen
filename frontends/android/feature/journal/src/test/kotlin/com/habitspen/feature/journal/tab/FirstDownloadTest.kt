package com.habitspen.feature.journal.tab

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

private const val ROWS = 1234

/** The Journal on a phone the account is still coming to (T-19). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class FirstDownloadTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private var news by mutableStateOf(SyncNews(arrivingRows = ROWS))
    private val state = JournalUiState(isReading = false, emptiness = Emptiness.NO_ENTRIES)
    private val actions = JournalActions(onWrite = {})

    private val banner
        get() = rule.compose.onNodeWithContentDescription("Downloading your journal… 1,234 items loaded so far")

    @Test
    public fun `while the account arrives the tab says so, and afterwards it says it is empty`() {
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                CompositionLocalProvider(LocalSyncNews provides news) {
                    JournalContent(state = state, onEvent = {}, actions = actions, bottomInset = 0.dp)
                }
            }
        }

        banner.assertIsDisplayed()
        rule.compose.onNodeWithText("Your journal is empty").assertDoesNotExist()

        news = SyncNews()

        banner.assertDoesNotExist()
        rule.compose.onNodeWithText("Your journal is empty").assertIsDisplayed()
    }

    @Test
    public fun `how it looks while it arrives`() {
        rule.capture(name = "e5_journal_arriving", motionLevel = MotionLevel.NONE) {
            CompositionLocalProvider(LocalSyncNews provides news) {
                JournalContent(state = state, onEvent = {}, actions = actions, bottomInset = 0.dp)
            }
        }
    }
}
