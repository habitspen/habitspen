package com.habitspen.core.ui

import androidx.compose.runtime.SideEffect
import com.habitspen.core.domain.groups.GroupNameProblem
import com.habitspen.core.domain.groups.MAX_GROUP_NAME
import com.habitspen.core.domain.limits.LimitRefusal
import com.habitspen.core.domain.limits.MAX_ACTIVE_HABITS
import com.habitspen.core.domain.limits.MAX_GROUPS
import com.habitspen.core.domain.limits.MAX_GROUPS_STORED
import com.habitspen.core.domain.limits.MAX_HABITS
import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.domain.limits.MAX_JOURNALS_STORED
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES_PER_DAY
import com.habitspen.core.domain.limits.MAX_LOGGED_HABIT_DAYS
import com.habitspen.core.domain.limits.MAX_PROMPTS
import com.habitspen.core.domain.limits.MAX_ROUTINES
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.testingandroid.ScreenshotRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.NumberFormat
import java.util.Locale

/** The words for a refused write, and that their numbers are the rules' own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
public class RefusalTextTest {

    @get:Rule
    public val rule: ScreenshotRule = ScreenshotRule()

    private val limits: Map<LimitRefusal, Int> = mapOf(
        LimitRefusal.ActiveHabits(LimitRefusal.Action.ADD) to MAX_ACTIVE_HABITS,
        LimitRefusal.ActiveHabits(LimitRefusal.Action.RESTORE) to MAX_ACTIVE_HABITS,
        LimitRefusal.Habits to MAX_HABITS,
        LimitRefusal.Routines to MAX_ROUTINES,
        LimitRefusal.Groups to MAX_GROUPS,
        LimitRefusal.GroupsStored to MAX_GROUPS_STORED,
        LimitRefusal.Journals to MAX_JOURNALS,
        LimitRefusal.JournalsStored to MAX_JOURNALS_STORED,
        LimitRefusal.JournalEntriesOnDay to MAX_JOURNAL_ENTRIES_PER_DAY,
        LimitRefusal.JournalEntries to MAX_JOURNAL_ENTRIES,
        LimitRefusal.Prompts to MAX_PROMPTS,
        LimitRefusal.LoggedDays to MAX_LOGGED_HABIT_DAYS,
    )

    @Test
    public fun everyLimitNamesTheNumberTheRulesEnforce() {
        val texts = textsOf(limits.keys.toList())

        for ((refusal, limit) in limits) {
            val written = NumberFormat.getIntegerInstance(Locale.US).format(limit)
            val text = texts.getValue(refusal)
            assertEquals("$refusal: $text", true, text.contains(" $written "))
        }
    }

    @Test
    public fun namesAndDaysReadAsInTodaysApp() {
        val texts = textsOf(
            listOf(
                WriteProblem.GroupName(GroupNameProblem.Missing),
                WriteProblem.GroupName(GroupNameProblem.TooLong),
                WriteProblem.DaysCantChange("Read"),
            ),
        ).values.toList()

        assertEquals("Type a name for the group.", texts[0])
        assertEquals("A group name can be up to $MAX_GROUP_NAME characters.", texts[1])
        assertEquals(
            "The days of Read have changed too many times to change them again without changing your past. " +
                "Its days stay as they are.",
            texts[2],
        )
    }

    private fun <T : WriteProblem> textsOf(problems: List<T>): Map<T, String> {
        val texts = LinkedHashMap<T, String>()
        rule.compose.setContent {
            val resolved = problems.map { it to refusalText(it) }
            SideEffect { texts.putAll(resolved) }
        }
        rule.compose.waitForIdle()
        return texts
    }
}
