package com.habitspen.app

import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import com.habitspen.core.data.NewHabit
import com.habitspen.core.data.StoreState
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
import org.robolectric.RuntimeEnvironment
import java.time.LocalDate
import java.time.LocalTime

private val TODAY: LocalDate = LocalDate.of(2026, 12, 25)
private const val WAIT_MS = 60_000L

/** A guest's phone with the habits *Read* and *Walk*, for tests that drive the whole app. */
internal class AppPhone : AutoCloseable {
    private val clock = MutableClock(date = TODAY, time = LocalTime.NOON)
    private val writer = UnconfinedTestDispatcher()
    private val temp = TempHabitStore.create(clock = clock, dispatcher = writer)
    private val lock = AppLock(temp.store, FakeAuthenticator())

    private val ids = mutableMapOf<String, String>()

    /** The habits' IDs by name. */
    val habits: Map<String, String>
        get() = ids

    init {
        runTest(writer) {
            temp.store.open()
            temp.store.state.first { it is StoreState.Ready }
            temp.store.startGuest()
            for (name in listOf("Read", "Walk")) {
                temp.store.habits.add(
                    NewHabit(
                        name = name,
                        kind = HabitKind.CHECK,
                        weekdays = WeekdayMask.EVERY_DAY,
                        startDate = TODAY.minusDays(3),
                    ),
                )
            }
            val ready = temp.store.state.value as StoreState.Ready
            ready.snapshot.habits.forEach { ids[it.name] = it.id.value }
        }
    }

    fun features(): Features {
        val app = RuntimeEnvironment.getApplication()
        val scope = TestScope(writer)
        val ringing = Ringing(
            reminders = Reminders(context = app, store = temp.store, clock = clock, scope = scope, io = writer),
            preview = RingPreview(context = app, scope = scope, io = writer),
        )
        return featuresOf(temp.store, clock, ringing, lock)
    }

    override fun close() {
        temp.close()
    }
}

internal fun ComposeContentTestRule.waitForDescription(description: String) {
    waitUntil(WAIT_MS) { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty() }
}

internal fun ComposeContentTestRule.waitUntilNoDescription(description: String) {
    waitUntil(WAIT_MS) { onAllNodesWithContentDescription(description).fetchSemanticsNodes().isEmpty() }
}

internal fun ComposeContentTestRule.waitForWords(words: String) {
    waitUntil(WAIT_MS) { onAllNodesWithText(words).fetchSemanticsNodes().isNotEmpty() }
}

internal fun ComposeContentTestRule.waitUntilNoWords(words: String) {
    waitUntil(WAIT_MS) { onAllNodesWithText(words).fetchSemanticsNodes().isEmpty() }
}
