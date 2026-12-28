package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val HABITS = 310
private const val STOPS = 128
private const val IN_EACH = 20
private const val SWIPES = 60

/** About what a screen and its surroundings hold. */
private const val NEAR = 30

/**
 * A full phone, 512 habits in 128 Routines each, closed the app on the A01: its rows and chips filled
 * the memory. Lists that heavy hold only what is near the screen (stage-f-check.md, 8).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HeavyTilesTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val compose: ComposeContentTestRule get() = rule.compose
    private val composed = mutableListOf<String>()

    private fun look(name: String) =
        HabitLook(id = HabitId(name), name = name, kind = HabitKind.CHECK, color = ColorKey.BLUE, icon = IconKey(""))

    private fun rows(routines: Int): List<HabitRowState> = List(HABITS) {
        HabitRowState(
            look = look("Habit $it"),
            days = WeekdayMask.EVERY_DAY,
            routineNames = List(routines) { routine -> "Routine $routine" },
            reminder = null,
            importance = Importance.MEDIUM,
        )
    }

    private fun stops(): List<TimelineStop> = List(STOPS) {
        TimelineStop(
            id = RoutineId("stop $it"),
            name = "Stop $it",
            color = ColorKey.ORANGE,
            time = null,
            featured = false,
            done = false,
            status = StopStatus.Later,
            chips = List(IN_EACH) { chip -> TimelineChip(look = look("Chip $chip"), done = false) },
        )
    }

    private fun show(rows: List<HabitRowState> = emptyList(), stops: List<TimelineStop> = emptyList()) {
        val state = TilesUiState(
            ready = true,
            activeCount = rows.size,
            parts = if (rows.isEmpty()) emptyList() else listOf(GroupPart(group = null, folded = false, rows = rows)),
            timeline = stops,
        )
        compose.setContent {
            CompositionLocalProvider(LocalRowProbe provides { composed += it }) {
                HpTheme {
                    TilesContent(
                        state = state,
                        onEvent = {},
                        actions = TilesActions({}, {}, {}, {}, {}, {}),
                        bottomInset = 0.dp,
                    )
                }
            }
        }
    }

    private fun swipes(count: Int, up: Boolean) = repeat(count) {
        compose.onNode(hasScrollAction()).performTouchInput {
            if (up) swipeUp(durationMillis = 80) else swipeDown(durationMillis = 80)
        }
        compose.waitForIdle()
    }

    @Test
    public fun aHeavyTimelineBelowHundredsOfHabitsStaysUnbuilt() {
        compose.mainClock.autoAdvance = false
        show(rows = rows(routines = 0), stops = stops())
        repeat(20) { compose.mainClock.advanceTimeByFrame() }

        compose.onNode(hasContentDescription(" Habit 0.", substring = true)).assertIsDisplayed()
        assertTrue("$composed", composed.none { it.startsWith("stop ") })
    }

    @Test
    public fun aHeavyTimelineHoldsOnlyTheStopsNearTheScreen() {
        show(stops = stops())

        swipes(count = SWIPES, up = true)
        compose.onNodeWithText("Stop 127").assertIsDisplayed()
        compose.onAllNodes(hasText("Stop 0")).assertCountEquals(0)
        val held = compose.onAllNodes(hasText("Stop ", substring = true)).fetchSemanticsNodes().size
        assertTrue("$held stops held", held <= NEAR)

        swipes(count = SWIPES, up = false)
        compose.onNodeWithText("Stop 0").assertIsDisplayed()
        compose.onAllNodes(hasText("Stop 127")).assertCountEquals(0)
    }

    /** A row names all its Routines under each other, so it may be taller than the screen. */
    @Test
    public fun habitsInVeryManyRoutinesAreHeldOnlyNearTheScreen() {
        show(rows = rows(routines = IN_EACH))
        compose.waitForIdle()
        assertTrue("$composed", composed.toSet().size in 2..NEAR)

        swipes(count = SWIPES * 2, up = true)

        assertEquals("every row can be reached", List(HABITS) { "Habit $it" }.toSet(), composed.toSet())
        compose.onAllNodes(hasContentDescription(" Habit 0.", substring = true)).assertCountEquals(0)
        val held = compose.onAllNodes(hasContentDescription(" Habit ", substring = true)).fetchSemanticsNodes().size
        assertTrue("$held rows held", held <= NEAR)
    }
}
