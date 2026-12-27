package com.habitspen.core.ui.tile

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.scoring.TileStreak
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val WRITE_MS = 300L
private const val GIVEN_UP_MS = 1_500L

/** What a percentage Tile shows between letting go of the bar and the store having it (T-08). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TilePercentTest {

    @get:Rule
    public val rule = createComposeRule()

    private var value by mutableStateOf<Int?>(null)
    private val asked = mutableListOf<Int>()

    private fun dragToSeventy() {
        rule.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                HabitTile(
                    state = HabitTileState(
                        id = HabitId("read"),
                        name = "Read",
                        kind = HabitKind.PERCENT,
                        color = ColorKey.BLUE,
                        icon = IconKey(""),
                        wide = true,
                        value = value,
                        streak = TileStreak(count = 0, lit = false),
                        streakBefore = 0,
                    ),
                    actions = HabitTileActions(onSetValue = { _, percent -> asked += percent }),
                )
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithContentDescription("Read progress").performTouchInput {
            down(Offset(x = width * 0.1f, y = centerY))
            repeat(6) { moveBy(Offset(x = width * 0.1f, y = 0f)) }
            up()
        }
        Snapshot.sendApplyNotifications()
        repeat(3) { rule.mainClock.advanceTimeByFrame() }
    }

    private fun shown(): String? = rule.onNodeWithContentDescription("Read progress")
        .fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)

    @Test
    public fun whatWasLetGoStaysUntilTheStoreHasIt() {
        dragToSeventy()
        assertEquals(listOf(70), asked)
        assertEquals("70%", shown())

        rule.mainClock.advanceTimeBy(WRITE_MS)
        assertEquals("70%", shown())
        value = 70
        Snapshot.sendApplyNotifications()
        rule.mainClock.advanceTimeBy(GIVEN_UP_MS)
        assertEquals("70%", shown())
    }

    @Test
    public fun aValueThatCouldNotBeSavedGoesBack() {
        dragToSeventy()

        rule.mainClock.advanceTimeBy(GIVEN_UP_MS)

        assertEquals("0%", shown())
    }
}
