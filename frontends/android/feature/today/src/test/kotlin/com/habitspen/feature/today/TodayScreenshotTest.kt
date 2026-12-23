package com.habitspen.feature.today

import androidx.compose.ui.unit.dp
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.today.menu.CreateMenu
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Today in every theme and at 2× text (stage-b.md §8). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class TodayScreenshotTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule(windowHeightDp = TALL)

    private val navigation = TodayNavigation({}, {}, {}, {})

    private fun tall(name: String, state: TodayUiState) {
        rule.capture(name = name, motionLevel = MotionLevel.NONE) {
            TodayScreen(state = state, onEvent = {}, navigation = navigation, navigationInset = 0.dp)
        }
    }

    @Test
    public fun today() {
        val state = todaySample()
        rule.captureMatrix(baseName = "b6_today") {
            TodayScreen(state = state, onEvent = {}, navigation = navigation, navigationInset = 0.dp)
        }
    }

    @Test
    public fun future() {
        tall("b6_today_future", todaySample(day = DAY.plusDays(1)))
    }

    @Test
    public fun empty() {
        tall("b7_today_empty", emptyToday(DAY).copy(empty = TodayEmpty.NO_HABITS))
    }

    @Test
    public fun restDay() {
        tall("b7_today_rest_day", emptyToday(DAY).copy(empty = TodayEmpty.NOTHING_SCHEDULED))
    }

    @Test
    public fun editLayout() {
        tall("b7_today_edit_layout", todaySample().copy(mode = TodayMode.EDITING))
    }

    @Test
    public fun perfectDay() {
        val score = DayScore(score = 100.0, perfect = true, streak = 12)
        tall("b7_today_perfect", todaySample().copy(score = score))
    }

    @Test
    public fun createMenu() {
        rule.capture(name = "b7_today_create_menu", heightDp = 640, motionLevel = MotionLevel.NONE) {
            CreateMenu(isOpen = true, onClose = {}, onNewRoutine = {}, onNewHabit = {}, bottomInset = 0.dp)
        }
    }

    private companion object {
        /** Tall enough for the whole tab. */
        const val TALL = 1180
    }
}
