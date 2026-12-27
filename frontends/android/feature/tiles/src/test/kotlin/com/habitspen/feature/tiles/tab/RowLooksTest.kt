package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.WeekdayMask
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DENSITY = 2f

/** G22. A ticked row in Group mode has a thicker edge, and today's app adds that edge to the row's height. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class RowLooksTest {

    @get:Rule
    public val compose = createComposeRule()

    private val row = HabitRowState(
        look = HabitLook(
            id = HabitId("read"),
            name = "Read",
            kind = HabitKind.CHECK,
            color = ColorKey.BLUE,
            icon = IconKey(""),
        ),
        days = WeekdayMask.EVERY_DAY,
        routineNames = emptyList(),
        reminder = null,
        importance = Importance.MEDIUM,
    )

    @Test
    fun `a ticked row stands 2 dp higher than one that isn't`() {
        compose.setContent {
            HpTheme {
                Column {
                    HabitRow(row = row, selected = false, onClick = {}, modifier = Modifier.testTag("open"))
                    HabitRow(row = row, selected = true, onClick = {}, modifier = Modifier.testTag("ticked"))
                }
            }
        }

        assertEquals(height("open") + 2f, height("ticked"), 0.5f)
    }

    private fun height(tag: String): Float =
        compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size.height / DENSITY
}
