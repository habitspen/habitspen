package com.habitspen.feature.settings.notifications

import android.app.Activity
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.core.net.toUri
import com.habitspen.core.designsystem.motion.HpMotion
import com.habitspen.core.designsystem.motion.MotionLevel
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.domain.routine.ReminderTarget
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.testingandroid.ScreenshotRule
import com.habitspen.feature.settings.navigation.NotificationsLinks
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.time.LocalTime

/** Settings › Notifications as it shows, and where its buttons and rows lead (ST-04). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w360dp-h640dp-xhdpi")
public class NotificationsPageTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val asked = mutableListOf<String>()
    private val actions = ReminderActions(
        onAllow = { asked += "allow" },
        onSettings = { asked += "settings" },
        onOnTime = { asked += "on time" },
    )
    private val links = NotificationsLinks(
        onEditHabit = { asked += "habit $it" },
        onEditRoutine = { asked += "routine $it" },
        onOpenTiles = { asked += "tiles" },
    )

    private val morning = RingRow(
        target = ReminderTarget.OfRoutine(RoutineId("r")),
        time = LocalTime.of(7, 0),
        name = "Morning",
        color = ColorKey.YELLOW,
        days = WeekdayMask.WEEKDAYS,
        sound = RoutineSound.CHIME,
    )
    private val water = RingRow(
        target = ReminderTarget.OfHabit(HabitId("h")),
        time = LocalTime.of(12, 30),
        name = "Drink water",
        color = ColorKey.AQUA,
        days = WeekdayMask.EVERY_DAY,
        sound = null,
    )

    private fun show(state: NotificationsUiState) {
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                NotificationsContent(state = state, actions = actions, links = links, onBack = {})
            }
        }
    }

    private fun picture(name: String, state: NotificationsUiState) {
        rule.captureMatrix(baseName = "d3_notifications_$name") {
            NotificationsContent(state = state, actions = actions, links = links, onBack = {})
        }
    }

    @Test
    public fun on() {
        picture("on", NotificationsUiState(card = ReminderCard.ON, rows = listOf(morning, water)))
    }

    @Test
    public fun off() {
        picture("off", NotificationsUiState(card = ReminderCard.OFF, canOpenSettings = true, rows = emptyList()))
    }

    @Test
    public fun lateWithTooMany() {
        val state = NotificationsUiState(card = ReminderCard.LATE, skipped = 50, rows = listOf(water))
        rule.capture(name = "d3_notifications_late") {
            NotificationsContent(state = state, actions = actions, links = links, onBack = {})
        }
    }

    @Test
    public fun aRowOpensItsOwnEditor() {
        show(NotificationsUiState(card = ReminderCard.ON, rows = listOf(morning, water)))
        val routine = "Edit Morning, 7:00 AM, Routine · Chime · weekdays"
        val habit = "Edit Drink water, 12:30 PM, Habit reminder · every day"
        val list = rule.compose.onNode(hasScrollToNodeAction())

        list.performScrollToNode(hasContentDescription(routine))
        rule.compose.onNodeWithContentDescription(routine).performClick()
        list.performScrollToNode(hasContentDescription(habit))
        rule.compose.onNodeWithContentDescription(habit).performClick()
        list.performScrollToNode(hasText("Change times on Habits"))
        rule.compose.onNodeWithText("Change times on Habits").performClick()

        assertEquals(listOf("routine r", "habit h", "tiles"), asked)
    }

    @Test
    public fun theButtonsOfEachState() {
        show(NotificationsUiState(card = ReminderCard.OFF, canOpenSettings = true, rows = emptyList()))

        rule.compose.onNodeWithText("Allow notifications").performClick()
        rule.compose.onNodeWithText("Open system settings").performClick()

        assertEquals(listOf("allow", "settings"), asked)
        rule.compose.onNodeWithText("Nothing is set to ring yet.", substring = true).assertIsDisplayed()
    }

    /** Android 12 and older have no such question, and Android then doesn't answer at all. */
    @Test
    public fun beforeAndroid13TheFirstTapCountsAsANo() {
        val answers = mutableListOf<Boolean>()
        val state = NotificationsUiState(card = ReminderCard.OFF, rows = emptyList())
        rule.compose.setContent {
            HpTheme(motion = HpMotion(MotionLevel.NONE)) {
                NotificationsContent(
                    state = state,
                    actions = rememberReminderActions(state) { answers += it },
                    links = links,
                    onBack = {},
                )
            }
        }

        val version = Build.VERSION.SDK_INT
        ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", Build.VERSION_CODES.S)
        try {
            rule.compose.onNodeWithText("Allow notifications").performClick()
            rule.compose.waitForIdle()
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION::class.java, "SDK_INT", version)
        }

        assertEquals(listOf(false), answers)
    }

    @Test
    public fun androidsPagesOpenForThisApp() {
        val context: Context = Robolectric.buildActivity(Activity::class.java).get()

        openNotificationSettings(context)
        val notifications = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, notifications.action)
        assertEquals(context.packageName, notifications.getStringExtra(Settings.EXTRA_APP_PACKAGE))

        openOnTimeSettings(context)
        val onTime = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("android.settings.REQUEST_SCHEDULE_EXACT_ALARM", onTime.action)
        assertEquals("package:${context.packageName}".toUri(), onTime.data)
    }
}
