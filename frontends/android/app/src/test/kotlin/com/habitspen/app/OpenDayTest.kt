package com.habitspen.app

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
import com.habitspen.core.designsystem.motion.HpHaptics
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.reminders.Reminders
import com.habitspen.core.reminders.RingPreview
import com.habitspen.core.security.AppLock
import com.habitspen.core.testing.MutableClock
import com.habitspen.core.testing.TempHabitStore
import com.habitspen.core.testingandroid.FakeAuthenticator
import com.habitspen.feature.tiles.navigation.Ringing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.LocalTime

private val TODAY: LocalDate = LocalDate.of(2026, 12, 23)
private const val WAIT_MS = 60_000L
private const val OPEN_HABIT = "Open Read"
private const val BACK = "Back to today"

/** The writer's way out; Today has no such word. */
private const val WRITER_CANCEL = "Cancel"

/** The button at the top of a habit's page, which Today has none of. */
private const val HABIT_PAGE = "Edit"

/** The ways from Home to a page and a sheet, and back to a day on Today (stage-c.md §3.5). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h1200dp-xhdpi")
public class OpenDayTest {

    @get:Rule
    public val compose = createComposeRule()

    private val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    private val writer = UnconfinedTestDispatcher()
    private val temp = TempHabitStore.create(clock = clock, dispatcher = writer)
    private var links: EntryLinks? = null
    private var barShown = true

    @After
    public fun close() {
        temp.close()
    }

    private fun ringing(): Ringing {
        val app = RuntimeEnvironment.getApplication()
        val scope = TestScope(writer)
        return Ringing(
            reminders = Reminders(context = app, store = temp.store, clock = clock, scope = scope, io = writer),
            preview = RingPreview(context = app, scope = scope, io = writer),
        )
    }

    private fun show() {
        runTest(writer) {
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            temp.store.startGuest()
            temp.store.habits.add(
                NewHabit(
                    name = "Read",
                    kind = HabitKind.CHECK,
                    weekdays = WeekdayMask.EVERY_DAY,
                    startDate = TODAY.minusDays(3),
                ),
            )
        }
        val real = featuresOf(temp.store, clock, ringing(), AppLock(temp.store, FakeAuthenticator()))
        val features = Features(
            account = real.account,
            today = real.today,
            tiles = real.tiles,
            journal = real.journal,
            stats = real.stats,
            settings = real.settings,
        ) { scope, given ->
            links = given
            real.entries.addTo(scope, given)
        }
        compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE), haptics = HpHaptics(enabled = false) {}) {
                HomeNavHost(
                    onEvent = {},
                    features = features,
                    onBarShown = { barShown = it },
                )
            }
        }
        waitFor(OPEN_HABIT)
    }

    private fun waitFor(description: String) {
        compose.waitUntil(WAIT_MS) {
            compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForWords(words: String) {
        compose.waitUntil(WAIT_MS) { compose.onAllNodesWithText(words).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    public fun `a Tile's icon opens the habit's page over the bar, and the way back closes it`() {
        show()

        compose.onNodeWithContentDescription(OPEN_HABIT).performClick()
        waitForWords(HABIT_PAGE)
        assertEquals(false, barShown)

        compose.onNodeWithContentDescription(BACK).performClick()
        waitFor(OPEN_HABIT)
        assertEquals(true, barShown)
    }

    @Test
    public fun `Settings opens its pages over the bar, and the way back closes them one at a time`() {
        show()
        compose.onNodeWithContentDescription("Settings, tab 5 of 5").performClick()
        waitForWords("Appearance")

        compose.onNodeWithText("About").performClick()
        waitForWords("Open-source licences")
        assertEquals(false, barShown)
        compose.onNodeWithText("Open-source licences").performClick()
        waitForWords("AndroidX & Jetpack Compose")
        compose.onNodeWithText("SQLite").performScrollTo().performClick()
        waitFor("Back to the licences")

        compose.onNodeWithContentDescription("Back to the licences").performClick()
        waitFor("Back to About")
        compose.onNodeWithContentDescription("Back to About").performClick()
        waitFor("Back to Settings")
        compose.onNodeWithContentDescription("Back to Settings").performClick()
        waitForWords("Appearance")
        assertEquals(true, barShown)
    }

    @Test
    public fun `the pen pill opens the writer as a sheet, which leaves the bar`() {
        show()

        compose.onNodeWithText("Write about today").performClick()

        waitForWords(WRITER_CANCEL)
        assertEquals(true, barShown)
    }

    @Test
    public fun `a day asked for from a page closes it and shows that day on Today`() {
        show()
        compose.onNodeWithContentDescription(OPEN_HABIT).performClick()
        waitForWords(HABIT_PAGE)

        compose.runOnIdle { links?.habitPage?.onOpenDay?.invoke(TODAY.minusDays(2)) }

        // Today, away from today: its header offers the way back, and the page's words are gone.
        waitFor(OPEN_HABIT)
        waitFor(BACK)
        compose.onNodeWithText(HABIT_PAGE).assertDoesNotExist()
    }
}
