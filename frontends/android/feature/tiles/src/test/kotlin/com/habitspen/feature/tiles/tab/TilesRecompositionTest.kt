package com.habitspen.feature.tiles.tab

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** S3 on Tiles: a change composes the row or card it touches, and no other. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TilesRecompositionTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val sample = tilesSample()
    private val grouping = tilesContent(snapshot = sample, today = DAY, minute = NOON).copy(mode = TilesMode.GROUPING)
    private var state by mutableStateOf(grouping)
    private val composed = mutableListOf<String>()
    private val onEvent: (TilesEvent) -> Unit = {}
    private val actions = TilesActions({}, {}, {}, {}, {}, {})

    private fun show() {
        rule.compose.setContent {
            CompositionLocalProvider(LocalRowProbe provides { composed += it }) {
                HpTheme {
                    TilesContent(state = state, onEvent = onEvent, actions = actions, bottomInset = 0.dp)
                }
            }
        }
        rule.compose.waitForIdle()
        composed.clear()
    }

    private fun change(to: TilesUiState): List<String> {
        state = to
        rule.compose.waitForIdle()
        return composed.toList().also { composed.clear() }
    }

    @Test
    public fun aStateBuiltAgainFromTheSameDataComposesNothing() {
        show()

        val again = tilesContent(snapshot = sample, today = DAY, minute = NOON).copy(mode = TilesMode.GROUPING)

        assertEquals(emptyList<String>(), change(again))
    }

    @Test
    public fun goingToRoutinesAndBackBuildsNoHabitAgain() {
        state = tilesContent(snapshot = sample, today = DAY, minute = NOON)
        show()

        change(state.copy(segment = TilesSegment.ROUTINES))

        assertEquals(emptyList<String>(), change(state.copy(segment = TilesSegment.HABITS)))
    }

    @Test
    public fun selectingOneHabitComposesOneRow() {
        show()
        val water = sample.habits.single { it.name == "Water" }.id

        assertEquals(listOf(water.value), change(grouping.copy(selected = setOf(water))))
    }

    @Test
    public fun oneTickComposesOneTimelineCardAndNoRow() {
        show()
        val stop = grouping.timeline.first()
        val ticked = stop.copy(chips = stop.chips.map { it.copy(done = true) })

        val changed = grouping.copy(timeline = listOf(ticked) + grouping.timeline.drop(1))

        assertEquals(listOf(stop.id.value), change(changed))
    }
}
