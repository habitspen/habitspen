package com.habitspen.feature.today

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.GroupId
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

/** About what a screen and its surroundings hold. */
private const val NEAR = 30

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
    public fun editLayoutBuildsNoFarTiles() {
        show()
        composed.clear()

        state = state.copy(mode = TodayMode.EDITING)
        rule.compose.waitForIdle()

        assertTrue("${composed.toSet().size} Tiles", composed.toSet().size in 6..NEAR)
        assertTrue(resizeButtons() in 6..NEAR)
    }

    /** What an arrow or a drag does to a Tile moves the far ones by the room of one Tile. */
    @Test
    public fun anotherOrderInEditLayoutBuildsNoFarTiles() {
        state = state.copy(mode = TodayMode.EDITING)
        show()
        composed.clear()

        val tiles = state.grid.tiles
        state = state.copy(grid = TodayTiles(tiles = listOf(tiles[1], tiles[0]) + tiles.drop(2)))
        rule.compose.waitForIdle()

        assertTrue("${composed.toSet().size} Tiles", composed.toSet().size <= 4)
    }

    @Test
    public fun openingALargeGroupBuildsOnlyWhatCanBeSeen() {
        state = inOneGroup(folded = true)
        show()
        composed.clear()

        state = inOneGroup(folded = false)
        rule.compose.waitForIdle()

        rule.compose.onNodeWithText("Habit 0").assertIsDisplayed()
        assertTrue("${composed.toSet().size} Tiles", composed.toSet().size in 6..NEAR)
    }

    /** What stood far below the Group comes up to its heading, and is there from the first frame on. */
    @Test
    public fun closingALargeGroupLeavesNoHoles() {
        state = inOneGroup(folded = false)
        show()
        rule.compose.onAllNodesWithText("After 0").assertCountEquals(0)
        rule.compose.mainClock.autoAdvance = false

        state = inOneGroup(folded = true)
        Snapshot.sendApplyNotifications()
        rule.compose.mainClock.advanceTimeByFrame()

        rule.compose.onAllNodesWithText("After 0").assertCountEquals(1)
        rule.compose.mainClock.autoAdvance = true
        rule.compose.waitForIdle()
        rule.compose.onNodeWithText("After 0").assertIsDisplayed()
        rule.compose.onAllNodesWithText("After ${TILES - 1}").assertCountEquals(0)
    }

    private fun inOneGroup(folded: Boolean): TodayUiState = emptyToday(DAY).copy(
        grid = TodayTiles(
            tiles = listOf("Habit" to "big", "After" to "z").flatMap { (name, group) ->
                List(TILES) { tileOf("$name $it", group = group) }
            },
            groups = listOf(
                TodayGroup(id = GroupId("big"), name = "Big", folded = folded),
                TodayGroup(id = GroupId("z"), name = "Last", folded = false),
            ),
        ),
    )

    private fun resizeButtons(): Int = rule.compose
        .onAllNodes(hasContentDescription("Make Habit", substring = true)).fetchSemanticsNodes().size

    @Test
    public fun aStateBuiltAgainFromTheSameDataComposesNothing() {
        show()
        composed.clear()

        state = dayWith(done = null)
        rule.compose.waitForIdle()

        assertEquals(emptyList<HabitId>(), composed.toList())
    }
}
