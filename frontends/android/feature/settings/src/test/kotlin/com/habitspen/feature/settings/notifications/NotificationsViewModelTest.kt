package com.habitspen.feature.settings.notifications

import android.app.NotificationManager
import android.content.Context
import com.habitspen.core.data.NewHabit
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.WeekdayMask
import com.habitspen.feature.settings.data.GuestPhone
import com.habitspen.feature.settings.data.withGuestPhone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager
import java.time.LocalDate
import java.time.LocalTime

private val TODAY: LocalDate = LocalDate.of(2026, 12, 25)

/** The card and the list of Settings › Notifications follow the phone and the habits (ST-04). */
// Reason: runCurrent is the test library's way to let the model work without passing time.
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class NotificationsViewModelTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val dispatcher = StandardTestDispatcher()

    @Before
    public fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    public fun resetMain() {
        Dispatchers.resetMain()
    }

    private fun phone(notifications: Boolean, onTime: Boolean) {
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(notifications)
        ShadowAlarmManager.setCanScheduleExactAlarms(onTime)
    }

    private suspend fun GuestPhone.addRinging(name: String) {
        store.habits.add(
            NewHabit(
                name = name,
                kind = HabitKind.CHECK,
                weekdays = WeekdayMask.EVERY_DAY,
                startDate = TODAY,
                reminderTime = LocalTime.of(8, 0),
            ),
        )
    }

    private fun GuestPhone.cardAfter(model: NotificationsViewModel, event: NotificationsEvent): ReminderCard {
        model.onEvent(event)
        scope.runCurrent()
        return model.state.value.card
    }

    @Test
    public fun `the card says what the phone allows at every return`() = runTest(dispatcher) {
        withGuestPhone(this, dispatcher) {
            val model = notificationsModel(TODAY)
            assertEquals(ReminderCard.CHECKING, model.state.value.card)

            phone(notifications = false, onTime = false)
            assertEquals(ReminderCard.OFF, cardAfter(model, NotificationsEvent.Shown))
            phone(notifications = true, onTime = false)
            assertEquals(ReminderCard.LATE, cardAfter(model, NotificationsEvent.Shown))
            phone(notifications = true, onTime = true)
            assertEquals(ReminderCard.ON, cardAfter(model, NotificationsEvent.Shown))
        }
    }

    @Test
    public fun `after a no Android's own page is offered`() = runTest(dispatcher) {
        withGuestPhone(this, dispatcher) {
            phone(notifications = false, onTime = true)
            val model = notificationsModel(TODAY)
            cardAfter(model, NotificationsEvent.Shown)
            assertFalse(model.state.value.canOpenSettings)

            assertEquals(ReminderCard.OFF, cardAfter(model, NotificationsEvent.Answered(allowed = false)))
            assertTrue(model.state.value.canOpenSettings)

            phone(notifications = true, onTime = true)
            assertEquals(ReminderCard.ON, cardAfter(model, NotificationsEvent.Answered(allowed = true)))
            assertFalse(model.state.value.canOpenSettings)
        }
    }

    @Test
    public fun `the list follows the habits, and what is over the limit is counted`() = runTest(dispatcher) {
        withGuestPhone(this, dispatcher) {
            val model = notificationsModel(TODAY)
            addRinging("Read")
            scope.runCurrent()
            assertEquals(listOf("Read"), model.state.value.rows?.map { it.name })
            assertEquals(0, model.state.value.skipped)

            repeat(64) { addRinging("Habit $it") }
            scope.runCurrent()
            assertEquals(65 * 7 - 450, model.state.value.skipped)
        }
    }
}
