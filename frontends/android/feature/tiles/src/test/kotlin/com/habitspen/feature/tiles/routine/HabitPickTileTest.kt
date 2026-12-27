package com.habitspen.feature.tiles.routine

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.testingandroid.sampleSnapshot
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The habits of a Routine's editor, as tall as today's app makes them (`_HabitPickTile`). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class HabitPickTileTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    @Config(fontScale = 2f)
    public fun `with very large text every tile has room for two lines at 1,15`() {
        show(name = "Read twenty pages of a good book before bed")

        val tile = compose.onNodeWithContentDescription("Read twenty", substring = true).getUnclippedBoundsInRoot()

        // Two lines of the name's size at 1.15, 16 round them and 4 to spare.
        val name = with(compose.density) { 15.sp.toDp() }
        assertEquals(name.value * 2 * 1.15f + 20f, (tile.bottom - tile.top).value, 1f)
    }

    @Test
    public fun `a habit with a short name has a tile of 64`() {
        show(name = "Run")

        val tile = compose.onNodeWithContentDescription("Run").getUnclippedBoundsInRoot()

        assertEquals(64.dp.value, (tile.bottom - tile.top).value, 0.5f)
    }

    private fun show(name: String) {
        var habit: com.habitspen.core.model.Habit? = null
        runTest(UnconfinedTestDispatcher()) {
            habit = sampleSnapshot(UnconfinedTestDispatcher(testScheduler)).habits.first()
        }
        val shown = checkNotNull(habit).copy(name = name)
        compose.setContent {
            HpTheme {
                RoutineHabitPicker(
                    habits = listOf(shown),
                    picked = emptyList(),
                    ringing = false,
                    onToggle = {},
                )
            }
        }
    }
}
