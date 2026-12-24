package com.habitspen.feature.today.routines

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.habitspen.core.designsystem.controls.HpTabSwipe
import com.habitspen.core.designsystem.controls.LocalHpTabSwipe
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.today.DAY
import com.habitspen.feature.today.RoutineCard
import com.habitspen.feature.today.RoutineStatus
import com.habitspen.feature.today.TodayRoutines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val STEP_MS = 30L

/** What the cards asked of the tabs. */
private class AskedOfTabs(enabled: Boolean) {
    var starts = 0
    var ends = 0
    var draggedPx = 0f
    val swipe = HpTabSwipe(
        isEnabled = { enabled },
        start = { starts++ },
        dragBy = { draggedPx += it },
        end = { ends++ },
    )
}

/** T-05: a drag that runs past the last Routine card goes on to the tabs (`today_carousel.dart`). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class CarouselSwipeTest {

    @get:Rule
    public val compose = createComposeRule()

    private val routines = TodayRoutines(
        cards = List(2) { index ->
            RoutineCard(
                id = RoutineId("r$index"),
                name = "Routine $index",
                icon = IconKey("sun"),
                color = ColorKey.ORANGE,
                time = null,
                status = RoutineStatus.Left(1),
                featured = false,
                finished = 0,
                rows = emptyList(),
            )
        },
        current = null,
    )

    private fun show(tabs: AskedOfTabs) {
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                CompositionLocalProvider(LocalHpTabSwipe provides tabs.swipe) {
                    RoutineCarousel(
                        routines = routines,
                        day = DAY,
                        isFuture = false,
                        actions = CarouselActions(onTick = {}, onEdit = {}),
                        modifier = Modifier.testTag("cards"),
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    /** One finger from [from] through each of [to], all as shares of the width, then up. */
    private fun drag(from: Float, vararg to: Float) {
        compose.onNodeWithTag("cards").performTouchInput {
            var at = from
            down(Offset(x = width * from, y = 60f))
            for (next in to) {
                repeat(10) { moveBy(Offset(x = width * (next - at) / 10f, y = 0f), delayMillis = STEP_MS) }
                at = next
            }
            up()
        }
        compose.waitForIdle()
    }

    private fun middleCardIs(index: Int) {
        compose.onNodeWithContentDescription("Routine $index, ", substring = true).assertIsDisplayed()
    }

    @Test
    public fun aDragFromAnEarlierCardPastTheLastOneGoesOnToTheTabs() {
        val tabs = AskedOfTabs(enabled = true)
        show(tabs)

        drag(from = 0.98f, 0.02f)

        assertEquals(1, tabs.starts)
        assertEquals(1, tabs.ends)
        assertTrue("the tabs got ${tabs.draggedPx} px", tabs.draggedPx < -30f && tabs.draggedPx > -100f)
        middleCardIs(1)
    }

    @Test
    public fun aDragBackGivesTheTabsBackFirstAndThenTurnsTheCards() {
        val tabs = AskedOfTabs(enabled = true)
        show(tabs)

        drag(from = 0.98f, 0.02f, 0.98f)

        assertEquals(1, tabs.ends)
        assertEquals(0f, tabs.draggedPx, 0.5f)
        middleCardIs(0)
    }

    @Test
    public fun tabsThatCannotBeSwipedAreLeftAlone() {
        val tabs = AskedOfTabs(enabled = false)
        show(tabs)

        drag(from = 0.98f, 0.02f)

        assertEquals(0, tabs.starts)
        middleCardIs(1)
    }
}
