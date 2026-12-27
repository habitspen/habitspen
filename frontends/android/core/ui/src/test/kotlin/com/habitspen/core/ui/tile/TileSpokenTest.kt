package com.habitspen.core.ui.tile

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A screen reader meets a Tile's name, streak and percent in one stop, as in today's app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TileSpokenTest {

    @get:Rule
    public val rule = createComposeRule()

    private fun show(wide: Boolean) {
        rule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HabitTile(
                    state = HabitTileState(
                        id = HabitId("read"),
                        name = "Read",
                        kind = HabitKind.PERCENT,
                        color = ColorKey.BLUE,
                        icon = IconKey(""),
                        wide = wide,
                        value = 40,
                        streak = TileStreak(count = 3, lit = true),
                        streakBefore = 2,
                    ),
                    actions = HabitTileActions(),
                )
            }
        }
        rule.waitForIdle()
    }

    /** Everything said at the stop that says the Tile's name. */
    private fun atTheName(): String {
        val said = rule.onNodeWithText("Read").fetchSemanticsNode().config
        val words = said.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        return (words + said.getOrNull(SemanticsProperties.ContentDescription).orEmpty()).joinToString()
    }

    private fun barSays(): List<String> = rule.onNodeWithContentDescription("Read progress")
        .fetchSemanticsNode().config[SemanticsProperties.ContentDescription]

    private fun nameStreakAndPercentAreOneStop() {
        val said = atTheName()

        assertTrue(said, "3-day streak" in said)
        assertTrue(said, "40" in said)
        // The bar stays a stop of its own, to be turned up and down.
        assertEquals(listOf("Read progress"), barSays())
    }

    @Test
    public fun `a wide tile says name, streak and percent together`() {
        show(wide = true)

        nameStreakAndPercentAreOneStop()
    }

    @Test
    public fun `a narrow tile says them together too`() {
        show(wide = false)

        nameStreakAndPercentAreOneStop()
    }
}
