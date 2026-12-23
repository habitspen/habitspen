package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The Tiles tab in the four themes and at 2× text, its other states in Light (stage-b.md §8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TilesScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val sample = tilesSample()
    private val browsing = tilesContent(snapshot = sample, today = DAY, minute = NOON)
    private val actions = TilesActions({}, {}, {}, {}, {}, {})

    private fun light(name: String, state: TilesUiState, sheets: Boolean = false) {
        rule.capture(name = name) {
            TilesContent(state = state, onEvent = {}, actions = actions, bottomInset = 0.dp)
            if (sheets) TilesSheets(state = state, onEvent = {})
        }
    }

    @Test
    public fun habits() {
        rule.captureMatrix(baseName = "b5_tiles_habits") {
            TilesContent(state = browsing, onEvent = {}, actions = actions, bottomInset = 0.dp)
        }
    }

    @Test
    public fun groupMode() {
        val picked = sample.habits.filter { it.name == "Water" || it.name == "Morning run" }.map { it.id }.toSet()
        light("b5_tiles_grouping", browsing.copy(mode = TilesMode.GROUPING, selected = picked))
    }

    @Test
    public fun reorder() {
        light("b5_tiles_reorder", browsing.copy(mode = TilesMode.REORDERING))
    }

    @Test
    public fun routines() {
        light("b5_tiles_routines", browsing.copy(segment = TilesSegment.ROUTINES))
    }

    @Test
    public fun empty() {
        light("b5_tiles_empty", TilesUiState(ready = true))
    }

    @Test
    public fun archivedOpen() {
        val only = browsing.copy(activeCount = 0, parts = emptyList(), timeline = emptyList())
        light("b5_tiles_all_archived", only)
    }

    @Test
    public fun timeline() {
        rule.captureMatrix(baseName = "b5_tiles_timeline") {
            TodayTimeline(stops = browsing.timeline, onTick = {}, modifier = Modifier.padding(18.dp))
        }
    }

    @Test
    public fun moveSheet() {
        light("b5_tiles_move_sheet", browsing.copy(sheet = TilesSheet.MoveTo(2, sample.groups)), sheets = true)
    }

    @Test
    public fun editGroupSheet() {
        val sheet = TilesSheet.EditGroup(sample.groups.first(), 2, sample.groups, confirmDelete = false)
        light("b5_tiles_group_sheet", browsing.copy(sheet = sheet), sheets = true)
    }

    @Test
    public fun deleteGroup() {
        val sheet = TilesSheet.EditGroup(sample.groups.first(), 2, sample.groups, confirmDelete = true)
        light("b5_tiles_group_delete", browsing.copy(sheet = sheet), sheets = true)
    }
}
