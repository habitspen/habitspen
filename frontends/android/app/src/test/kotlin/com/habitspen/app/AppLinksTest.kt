package com.habitspen.app

import android.content.Intent
import com.habitspen.core.reminders.ReminderTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val HABIT = AppLink.Reminder.OfHabit("7f3a")

/** What a tapped notification says, and when it counts (SH-15, stage-d.md §5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class AppLinksTest {

    private fun tap(text: String? = "habit:7f3a", flags: Int = 0): Intent =
        Intent().putExtra(ReminderTap.EXTRA, text).addFlags(flags)

    @Test
    public fun `a habit's and a Routine's reminder are read`() {
        assertEquals(HABIT, reminderLinkOf("habit:7f3a"))
        assertEquals(AppLink.Reminder.OfRoutine("a:b"), reminderLinkOf("routine:a:b"))
    }

    @Test
    public fun `anything else is no link`() {
        for (text in listOf(null, "", "habit", "habit:", ":7f3a", "note:7f3a", "Habit:7f3a", "7f3a")) {
            assertNull(text, reminderLinkOf(text))
        }
    }

    @Test
    public fun `a start from a notification follows it`() {
        assertEquals(HABIT, linkAtStart(tap(), isNewActivity = true))
    }

    @Test
    public fun `a turned phone doesn't follow it a second time`() {
        assertNull(linkAtStart(tap(), isNewActivity = false))
    }

    @Test
    public fun `coming back through the recent apps doesn't follow it again`() {
        assertNull(linkAtStart(tap(flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY), isNewActivity = true))
    }

    @Test
    public fun `a tap while the app is open is read, and a start from the launcher has none`() {
        assertEquals(HABIT, linkOf(tap()))
        assertNull(linkOf(Intent(Intent.ACTION_MAIN)))
    }
}
