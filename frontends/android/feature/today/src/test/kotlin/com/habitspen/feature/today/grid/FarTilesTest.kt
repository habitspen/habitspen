package com.habitspen.feature.today.grid

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.today.DAY
import com.habitspen.feature.today.TodayNavigation
import com.habitspen.feature.today.TodayScreen
import com.habitspen.feature.today.TodayTiles
import com.habitspen.feature.today.emptyToday
import com.habitspen.feature.today.tileOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val MANY = 60
private const val LAST = "Tile $MANY"

private object SizedWindow : WindowInfo {
    override val containerSize: IntSize = IntSize(width = 720, height = 1600)
    override val isWindowFocused: Boolean = true
}

/** Tiles far from the screen are empty boxes; the ones on it never are (S7). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
public class FarTilesTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = 800)

    private val compose: ComposeContentTestRule get() = rule.compose
    private val many = emptyToday(DAY).copy(grid = TodayTiles(tiles = (1..MANY).map { tileOf("Tile $it") }))
    private var isShown by mutableStateOf(true)

    @Test
    public fun onlyTilesNearTheScreenAreBuilt() {
        compose.setContent { Today() }
        compose.waitForIdle()

        compose.onNodeWithText("Tile 1").assertIsDisplayed()
        compose.onAllNodesWithText(LAST).assertCountEquals(0)
    }

    /** As when Android rebuilds the app (dark mode, a turned phone) while another tab is open. */
    @Test
    public fun rebuiltBehindAnotherTabItLeavesNoHoles() {
        val saved = StateRestorationTester(compose)
        saved.setContent { Today() }
        compose.waitForIdle()
        compose.onNodeWithText("Write about today").performScrollTo()
        compose.waitForIdle()
        compose.onNodeWithText(LAST).assertIsDisplayed()

        isShown = false
        compose.waitForIdle()
        saved.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        isShown = true
        compose.waitForIdle()

        compose.onNodeWithText(LAST).assertIsDisplayed()
        compose.onAllNodesWithText("Tile 1").assertCountEquals(0)
    }

    @Composable
    private fun Today() {
        HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
            CompositionLocalProvider(LocalWindowInfo provides SizedWindow) {
                Page {
                    TodayScreen(
                        state = many,
                        onEvent = {},
                        navigation = TodayNavigation(
                            onOpenHabit = {},
                            onNewHabit = {},
                            onEditRoutine = {},
                            onWrite = {},
                        ),
                        navigationInset = 0.dp,
                    )
                }
            }
        }
    }

    /** A tab as the Home shell keeps it: hidden means not placed, with a stopped lifecycle. */
    @Composable
    private fun Page(content: @Composable () -> Unit) {
        val owner = rememberLifecycleOwner(
            maxLifecycle = if (isShown) Lifecycle.State.RESUMED else Lifecycle.State.CREATED,
        )
        Box(
            modifier = Modifier.layout { measurable, constraints ->
                val page = measurable.measure(constraints)
                layout(width = page.width, height = page.height) { if (isShown) page.placeWithLayer(x = 0, y = 0) }
            },
        ) {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) { content() }
        }
    }
}
