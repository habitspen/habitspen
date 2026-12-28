package com.habitspen.feature.tiles.tab

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testingandroid.hasGlassTopLine
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** ST-03. On Liquid Glass the Tiles tab's rows have the light line along their top, as today's app's do. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class GlassRowsTest {

    @get:Rule
    public val compose = createComposeRule()

    private val look = HabitLook(
        id = HabitId("read"),
        name = "Read",
        kind = HabitKind.CHECK,
        color = ColorKey.BLUE,
        icon = IconKey(""),
    )

    @Test
    fun `a Routine's row has the line`() {
        compose.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                Column(Modifier.background(HpColors.GlassBase)) {
                    RoutineRow(
                        row = RoutineRowState(
                            id = RoutineId("morning"),
                            name = "Morning",
                            icon = IconKey(""),
                            color = ColorKey.ORANGE,
                            time = null,
                            days = WeekdayMask.EVERY_DAY,
                            habitCount = 1,
                            doneToday = false,
                        ),
                        onClick = {},
                        modifier = Modifier.testTag("routine"),
                    )
                }
            }
        }

        assertTrue("routine", compose.onNodeWithTag("routine", useUnmergedTree = true).hasGlassTopLine())
    }

    @Test
    fun `a habit's row and an archived one have the line`() {
        compose.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                Column(Modifier.background(HpColors.GlassBase)) {
                    HabitRow(
                        row = HabitRowState(look, WeekdayMask.EVERY_DAY, emptyList(), null, Importance.MEDIUM),
                        selected = null,
                        onClick = {},
                        modifier = Modifier.testTag("habit"),
                    )
                    ArchivedRow(look = look, onOpen = {}, onRestore = {}, modifier = Modifier.testTag("archived"))
                }
            }
        }

        assertTrue("habit", compose.onNodeWithTag("habit", useUnmergedTree = true).hasGlassTopLine())
        assertTrue("archived", compose.onNodeWithTag("archived", useUnmergedTree = true).hasGlassTopLine())
    }
}
