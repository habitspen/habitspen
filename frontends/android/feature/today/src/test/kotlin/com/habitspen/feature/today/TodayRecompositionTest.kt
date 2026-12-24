package com.habitspen.feature.today

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitId
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.today.grid.LocalTileProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TILES = 50

/** S3 and S7 on Today: one tick composes one Tile, and Tiles far away are not built. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TodayRecompositionTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val composed = mutableListOf<HabitId>()
    private var state by mutableStateOf(dayWith(done = null))

    private fun dayWith(done: Int?): TodayUiState = emptyToday(DAY).copy(
        grid = TodayTiles(
            tiles = List(TILES) { tileOf("Habit $it", value = 100.takeIf { _ -> it == done }) },
        ),
        score = DayScore(score = if (done == null) 0.0 else 2.0),
    )

    private fun show() {
        rule.compose.setContent {
            CompositionLocalProvider(LocalTileProbe provides { composed += it }) {
                HpTheme(motion = HpMotion(MotionLevel.FULL), haptics = HpHaptics(enabled = false) {}) {
                    TodayScreen(
                        state = state,
                        onEvent = {},
                        navigation = TodayNavigation({}, {}, {}, {}),
                        navigationInset = 0.dp,
                    )
                }
            }
        }
        rule.compose.waitForIdle()
    }

    @Test
    public fun tilesFarFromTheScreenAreNotBuilt() {
        show()

        assertTrue("${composed.toSet().size} Tiles", composed.toSet().size in 6..24)
    }

    @Test
    public fun oneTickComposesOneTile() {
        show()
        composed.clear()
        rule.compose.mainClock.autoAdvance = false

        state = dayWith(done = 2)
        Snapshot.sendApplyNotifications()
        repeat(3) { rule.compose.mainClock.advanceTimeByFrame() }

        assertEquals(listOf(HabitId("Habit 2")), composed.toList())
    }

    /** The Tiles far away move by the room of one Tile, which nobody sees: they stay empty boxes. */
    @Test
    public fun aTickThatSendsATileToCompletedBuildsNoFarTiles() {
        show()
        composed.clear()

        state = dayWith(done = 2)
        rule.compose.waitForIdle()

        assertTrue("${composed.toSet().size} Tiles", composed.toSet().size in 1..4)
    }

    @Test
    public fun aStateBuiltAgainFromTheSameDataComposesNothing() {
        show()
        composed.clear()

        state = dayWith(done = null)
        rule.compose.waitForIdle()

        assertEquals(emptyList<HabitId>(), composed.toList())
    }
}
