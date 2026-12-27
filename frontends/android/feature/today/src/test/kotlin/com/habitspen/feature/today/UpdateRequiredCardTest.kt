package com.habitspen.feature.today

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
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

private const val TITLE = "Update required"

/** The server wants a newer app: Today says so for as long as it does (T-19, SY-05). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class UpdateRequiredCardTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val navigation = TodayNavigation({}, {}, {}, {})

    @Test
    public fun `the card stands on Today, and only then`() {
        var news by mutableStateOf(SyncNews(updateRequired = true))
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                CompositionLocalProvider(LocalSyncNews provides news) {
                    TodayScreen(state = todaySample(), onEvent = {}, navigation = navigation, navigationInset = 0.dp)
                }
            }
        }

        rule.compose.onNodeWithText(TITLE).assertIsDisplayed()

        news = SyncNews()

        rule.compose.onNodeWithText(TITLE).assertDoesNotExist()
    }

    @Test
    public fun `how the card looks`() {
        rule.captureMatrix(baseName = "e5_update_required") {
            CompositionLocalProvider(LocalSyncNews provides SyncNews(updateRequired = true)) {
                TodayScreen(state = todaySample(), onEvent = {}, navigation = navigation, navigationInset = 0.dp)
            }
        }
    }
}
