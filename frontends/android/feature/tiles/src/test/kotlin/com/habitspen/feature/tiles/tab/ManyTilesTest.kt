package com.habitspen.feature.tiles.tab

import android.content.ContentResolver
import android.provider.Settings
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HABITS = 310
private const val STOPS = 128
private const val SWIPES = 60

/** About what a screen and its surroundings hold. */
private const val NEAR = 30

/** What the lists of the tab may build in one frame while they fill up. */
private const val A_FEW = 6

/** Well over two screens. */
private const val FAR_PX = 4_000f

/** A full Tiles tab: the first look builds only what can be seen, and the rest follows in the quiet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class ManyTilesTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val phone = StateRestorationTester(rule.compose)
    private val composed = mutableListOf<String>()
    private var isShown by mutableStateOf(true)
    private val events = mutableListOf<TilesEvent>()
    private var state by mutableStateOf(full(groups = 0))

    private fun look(name: String) =
        HabitLook(id = HabitId(name), name = name, kind = HabitKind.CHECK, color = ColorKey.BLUE, icon = IconKey(""))

    private fun row(name: String) = HabitRowState(
        look = look(name),
        days = WeekdayMask.EVERY_DAY,
        routineNames = emptyList(),
        reminder = null,
        importance = Importance.MEDIUM,
    )

    /** All habits without a Group, or spread over [groups] of them. */
    private fun full(groups: Int, stops: Int = STOPS): TilesUiState {
        val rows = List(HABITS) { row("Habit $it") }
        return TilesUiState(
            ready = true,
            activeCount = HABITS,
            groupCount = groups,
            parts = if (groups == 0) {
                listOf(GroupPart(group = null, folded = false, rows = rows))
            } else {
                rows.chunked(HABITS / groups).mapIndexed { index, part ->
                    val group = Group(id = GroupId("g$index"), name = "Group $index", position = index)
                    GroupPart(group = group, folded = false, rows = part)
                }
            },
            reorder = if (groups == 0) {
                rows.mapIndexed { at, row ->
                    ReorderRow.Item(look = row.look, groupId = null, canUp = at > 0, canDown = at < rows.lastIndex)
                }
            } else {
                rows.chunked(HABITS / groups).flatMapIndexed { index, part ->
                    val group = Group(id = GroupId("g$index"), name = "Group $index", position = index)
                    listOf(ReorderRow.Heading(group = group, canUp = index > 0, canDown = true)) +
                        part.map { ReorderRow.Item(look = it.look, groupId = group.id, canUp = true, canDown = true) }
                }
            },
            archived = List(HABITS) { look("Old $it") },
            timeline = List(stops) {
                TimelineStop(
                    id = RoutineId("stop $it"),
                    name = "Stop $it",
                    color = ColorKey.ORANGE,
                    time = null,
                    featured = false,
                    done = false,
                    status = StopStatus.Later,
                    chips = listOf(TimelineChip(look = look("Chip $it"), done = false)),
                )
            },
        )
    }

    private fun show(first: TilesUiState) {
        state = first
        phone.setContent {
            CompositionLocalProvider(LocalRowProbe provides { composed += it }) {
                HpTheme {
                    TilesContent(
                        state = state,
                        onEvent = { events += it },
                        actions = TilesActions({}, {}, {}, {}, {}, {}),
                        bottomInset = 0.dp,
                        modifier = Modifier.layout { measurable, constraints ->
                            val page = measurable.measure(constraints)
                            layout(width = page.width, height = page.height) {
                                if (isShown) page.placeWithLayer(x = 0, y = 0)
                            }
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun built(): Int = composed.toSet().size

    /** Lets [frames] pass and says how many rows the busiest of them built. */
    private fun busiestFrame(frames: Int): Int {
        compose.mainClock.autoAdvance = false
        Snapshot.sendApplyNotifications()
        return List(frames) {
            composed.clear()
            compose.mainClock.advanceTimeByFrame()
            composed.size
        }.max()
    }

    @Test
    public fun theFirstLookBuildsOnlyWhatCanBeSeen() {
        compose.mainClock.autoAdvance = false
        show(full(groups = 0))
        compose.mainClock.advanceTimeByFrame()

        compose.onNode(habit("Habit 0")).assertIsDisplayed()
        assertTrue("${built()} rows", built() in 6..NEAR)
    }

    /** The rest follows a few rows at a time, and then stays, so scrolling has nothing to build. */
    @Test
    public fun theOtherRowsFollowInTheQuiet() {
        compose.mainClock.autoAdvance = false
        show(full(groups = 0))

        assertTrue(busiestFrame(frames = 60) <= A_FEW)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        composed.clear()
        repeat(SWIPES) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp(durationMillis = 80) } }
        compose.waitForIdle()
        // Only the rows the finger lands on, which show that they are touched.
        assertTrue("$composed", composed.toSet().size <= A_FEW)
    }

    @Test
    public fun manySmallGroupsAreNoReasonToBuildMore() {
        compose.mainClock.autoAdvance = false
        show(full(groups = 100))
        compose.mainClock.advanceTimeByFrame()

        compose.onNodeWithText("Group 0").assertIsDisplayed()
        assertTrue("${built()} rows", built() in 4..NEAR)
    }

    /** Group mode changes every row, and an opened Group or Archived brings many: none makes a pause. */
    @Test
    public fun whatChangesManyRowsStartsWithThoseThatCanBeSeen() {
        show(full(groups = 2).folded())
        compose.onNodeWithText("Group 0").assertIsDisplayed()

        state = full(groups = 2)
        assertTrue("a Group opens", busiestFrame(frames = 30) in 4..NEAR)

        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        state = state.copy(mode = TilesMode.GROUPING)
        assertTrue("Group mode", busiestFrame(frames = 30) in 4..NEAR)

        state = full(groups = 0).copy(activeCount = 0, parts = emptyList(), timeline = emptyList())
        compose.mainClock.advanceTimeByFrame()
        compose.mainClock.advanceTimeByFrame()
        compose.onNode(hasContentDescription("Restore Old 0")).assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Restore Old 100")).assertCountEquals(0)
    }

    /** Reorder swaps every row for one with a handle and arrows: those that can be seen come first. */
    @Test
    public fun reorderStartsWithTheRowsThatCanBeSeen() {
        show(full(groups = 2))

        state = state.copy(mode = TilesMode.REORDERING)
        assertTrue("Reorder", busiestFrame(frames = 30) in 4..NEAR)

        assertTrue(busiestFrame(frames = 30) <= A_FEW)
    }

    @Test
    public fun inALongReorderListARowDragsPastItsNeighbour() {
        show(full(groups = 0).copy(mode = TilesMode.REORDERING))

        compose.onNode(hasContentDescription("Drag Habit 1")).performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 90.dp.toPx(), durationMillis = 300)
        }
        compose.waitForIdle()

        assertEquals(listOf<TilesEvent>(TilesEvent.DropRow(key = habitKey(HabitId("Habit 1")), to = 2)), events)
    }

    /** The page scrolls under the drag, and rows are built as they come near: the drag goes on. */
    @Test
    public fun aDragLastsWhileThePageScrolls() {
        show(full(groups = 0).copy(mode = TilesMode.REORDERING))
        val handle = compose.onNode(hasContentDescription("Drag Habit 1"))
        handle.performTouchInput {
            down(center)
            moveBy(Offset(x = 0f, y = 40.dp.toPx()))
        }

        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, FAR_PX) }
        compose.waitForIdle()
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -FAR_PX) }
        compose.waitForIdle()
        handle.performTouchInput {
            moveBy(Offset(x = 0f, y = 50.dp.toPx()))
            up()
        }
        compose.waitForIdle()

        assertEquals(listOf<TilesEvent>(TilesEvent.DropRow(key = habitKey(HabitId("Habit 1")), to = 2)), events)
    }

    /** A step with an arrow builds the rows it changes again, not the hundreds that stand still. */
    @Test
    public fun aStepInALongListBuildsOnlyTheRowsItChanges() {
        show(full(groups = 0).copy(mode = TilesMode.REORDERING))
        composed.clear()

        state = state.copy(reorder = movedRows(rows = state.reorder, from = 0, to = 1))
        compose.waitForIdle()

        assertTrue("${built()} rows", built() in 2..A_FEW)
    }

    /** One row at a time: a finger on another handle neither takes the drag over nor drops it. */
    @Test
    public fun aSecondFingerOnAnotherHandleLeavesTheDragAlone() {
        show(full(groups = 0).copy(mode = TilesMode.REORDERING))
        val first = middleOf("Drag Habit 1")
        val other = middleOf("Drag Habit 4")
        val step = with(compose.density) { 45.dp.toPx() }

        compose.onRoot().performTouchInput {
            down(pointerId = 0, position = first)
            moveBy(pointerId = 0, delta = Offset(x = 0f, y = step))
            down(pointerId = 1, position = other)
            moveBy(pointerId = 1, delta = Offset(x = 0f, y = -step))
            up(pointerId = 1)
        }
        compose.waitForIdle()
        assertEquals(emptyList<TilesEvent>(), events)

        compose.onRoot().performTouchInput {
            moveBy(pointerId = 0, delta = Offset(x = 0f, y = step))
            up(pointerId = 0)
        }
        compose.waitForIdle()

        assertEquals(listOf<TilesEvent>(TilesEvent.DropRow(key = habitKey(HabitId("Habit 1")), to = 2)), events)
    }

    private fun middleOf(description: String): Offset =
        compose.onNode(hasContentDescription(description)).fetchSemanticsNode().boundsInRoot.center

    private fun TilesUiState.folded() = copy(parts = parts.map { it.copy(folded = true) })

    @Test
    public fun scrollingFindsEveryRowInItsOrder() {
        show(full(groups = 0, stops = 3))

        repeat(SWIPES) {
            compose.onNode(hasScrollAction()).performTouchInput { swipeUp(durationMillis = 80) }
            compose.waitForIdle()
        }

        compose.onNodeWithText("Stop 2").assertIsDisplayed()
        val met = composed.filter { it.startsWith("Habit") }.distinct()
        assertEquals(List(HABITS) { "Habit $it" }, met)
    }

    /** Android rebuilds the screen when the phone turns: the place in the list is kept, without holes. */
    @Test
    public fun rebuiltInTheMiddleOfTheListItShowsTheSameRows() {
        show(full(groups = 0))
        repeat(4) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() } }
        compose.waitForIdle()
        val before = visibleHabits()
        assertTrue("$before", before.size >= 4 && "Habit 0" !in before)

        phone.emulateSavedInstanceStateRestore()
        compose.waitForIdle()

        assertEquals(before, visibleHabits())
    }

    /** The Home shell builds a tab before its first look, but doesn't place it: nothing says where it is. */
    @Test
    public fun builtBehindAnotherTabItIsWholeAtTheFirstLook() {
        isShown = false
        show(full(groups = 0))
        assertTrue("${built()} rows", built() in 6..NEAR)

        isShown = true
        compose.waitForIdle()

        val rows = compose.onAllNodes(hasContentDescription("Edit Habit", substring = true)).fetchSemanticsNodes().size
        assertTrue("$rows rows", rows > ROWS_AT_ONCE)
    }

    private fun visibleHabits(): List<String> = List(HABITS) { "Habit $it" }.filter { name ->
        compose.onAllNodes(habit(name)).fetchSemanticsNodes().any { it.boundsInRoot.height > 0f }
    }

    /** A habit's row, which speaks as one: "Edit Habit 1. Every day…". */
    private fun habit(name: String): SemanticsMatcher = hasContentDescription(" $name.", substring = true)

    @Test
    public fun timesFollowThePhonesTwelveOrTwentyFourHours() {
        writeTimesIn("12")
        show(tilesContent(snapshot = tilesSample(), today = DAY, minute = NOON))
        compose.onAllNodes(hasText("7:00")).assertCountEquals(1)

        writeTimesIn("24")
        compose.waitForIdle()

        compose.onAllNodes(hasText("7:00")).assertCountEquals(0)
        compose.onAllNodes(hasText("07:00")).assertCountEquals(1)
    }

    private fun writeTimesIn(hours: String) {
        val resolver: ContentResolver = RuntimeEnvironment.getApplication().contentResolver
        Settings.System.putString(resolver, Settings.System.TIME_12_24, hours)
        resolver.notifyChange(Settings.System.getUriFor(Settings.System.TIME_12_24), null)
    }
}
