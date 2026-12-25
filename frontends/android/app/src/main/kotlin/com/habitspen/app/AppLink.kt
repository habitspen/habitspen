package com.habitspen.app

import android.content.Intent
import androidx.compose.runtime.Immutable
import com.habitspen.core.reminders.ReminderTap

private const val OF_HABIT = "habit"
private const val OF_ROUTINE = "routine"

/** A place in the app that something outside it asked for (ADR 0005 rule 8). */
public sealed interface AppLink {
    /** A tap on a reminder (stage-d.md §5). */
    @Immutable
    public sealed interface Reminder : AppLink {
        /** A habit's reminder: its page opens over Today. */
        public data class OfHabit(
            /** The habit. */
            val id: String,
        ) : Reminder

        /** A Routine's reminder: Today opens. */
        public data class OfRoutine(
            /** The Routine. */
            val id: String,
        ) : Reminder
    }
}

/** The link that [text] spells, `habit:<id>` or `routine:<id>`, or null when it is neither. */
internal fun reminderLinkOf(text: String?): AppLink.Reminder? {
    val kind = text?.substringBefore(':', missingDelimiterValue = "")
    val id = text?.substringAfter(':', missingDelimiterValue = "").orEmpty()
    return when {
        id.isEmpty() -> null
        kind == OF_HABIT -> AppLink.Reminder.OfHabit(id)
        kind == OF_ROUTINE -> AppLink.Reminder.OfRoutine(id)
        else -> null
    }
}

/**
 * The link of the intent that made the activity. Nothing for an activity Android made again, after
 * a turned phone or a closed process, and nothing for one brought back from the recent apps, so
 * that a tap is followed once.
 */
internal fun linkAtStart(intent: Intent, isNewActivity: Boolean): AppLink.Reminder? {
    val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
    return if (isNewActivity && !fromRecents) linkOf(intent) else null
}

/** The link [intent] carries, or null. */
internal fun linkOf(intent: Intent): AppLink.Reminder? = reminderLinkOf(intent.getStringExtra(ReminderTap.EXTRA))
