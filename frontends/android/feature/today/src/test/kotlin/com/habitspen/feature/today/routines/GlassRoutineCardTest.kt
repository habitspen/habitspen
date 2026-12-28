package com.habitspen.feature.today.routines

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.theme.HpColors
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.testingandroid.hasGlassTopLine
import com.habitspen.feature.today.RoutineCard
import com.habitspen.feature.today.RoutineStatus
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** T-05. On Liquid Glass the Routine that matters now has the light line over its coloured edge. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class GlassRoutineCardTest {

    @get:Rule
    public val compose = createComposeRule()

    @Test
    public fun `the featured card has the line`() {
        val card = RoutineCard(
            id = RoutineId("morning"),
            name = "Morning",
            icon = IconKey("sun"),
            color = ColorKey.ORANGE,
            time = null,
            status = RoutineStatus.Left(1),
            featured = true,
            finished = 0,
            rows = emptyList(),
        )
        compose.setContent {
            HpTheme(theme = ThemeId.GLASS) {
                Box(Modifier.background(HpColors.GlassBase).testTag("card").width(280.dp)) {
                    RoutineCardView(
                        card = card,
                        isActive = true,
                        isOpen = false,
                        isFuture = false,
                        actions = CarouselActions(onTick = {}, onEdit = {}),
                        onToggle = {},
                    )
                }
            }
        }

        assertTrue(compose.onNodeWithTag("card").hasGlassTopLine())
    }
}
