package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_ENTRY_BODY
import com.habitspen.core.domain.limits.MAX_ENTRY_TITLE
import com.habitspen.core.domain.limits.MAX_PROMPT_TEXT
import com.habitspen.core.domain.limits.MAX_SOURCE_LABEL
import com.habitspen.core.domain.limits.MAX_TAGS
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.trimWhiteSpace
import java.time.Instant

private val TAG_WORD = Regex("^[a-z0-9][a-z0-9_-]{0,29}$")

internal val JOURNAL_ENTRY_FIELDS: Set<String> = with(BackupFields) {
    setOf(
        ID, DAY, ENTRY_AT, TITLE, BODY, JOURNAL_ID, MOOD, TAGS, HABIT_ID, ROUTINE_ID, PROMPT_TEXT, SOURCE_LABEL,
        UPDATED_AT, DELETED,
    )
}

internal fun journalEntryOf(row: Map<String, FieldValue>, moment: BackupMoment): JournalEntry {
    val habitId = row.optionalId(BackupFields.HABIT_ID)
    val routineId = row.optionalId(BackupFields.ROUTINE_ID)
    required(habitId == null || routineId == null)
    val body = row.present(BackupFields.BODY).asText(max = MAX_ENTRY_BODY)
    required(body.trimWhiteSpace().isNotEmpty())
    val entryAt = row.present(BackupFields.ENTRY_AT).asWhole(EARLIEST_ENTRY_MS..MAX_SAFE_INTEGER)
    required(entryAt <= moment.latestMillis)
    return JournalEntry(
        id = JournalEntryId(row.id()),
        journalId = row.optionalId(BackupFields.JOURNAL_ID)?.let(::JournalId),
        day = row.pastDay(BackupFields.DAY, moment),
        entryAt = Instant.ofEpochMilli(entryAt),
        body = body,
        title = titleOf(row),
        mood = row.present(BackupFields.MOOD)?.let { Mood.fromWire(it.asText()) ?: throw BadRow() },
        tags = tagsOf(row),
        link = habitId?.let { JournalLink.ToHabit(HabitId(it)) }
            ?: routineId?.let { JournalLink.ToRoutine(RoutineId(it)) },
        promptText = row.text(BackupFields.PROMPT_TEXT, MAX_PROMPT_TEXT, fallback = ""),
        sourceLabel = row.text(BackupFields.SOURCE_LABEL, MAX_SOURCE_LABEL, fallback = ""),
        updatedAt = row.changedAt(moment),
    )
}

private fun titleOf(row: Map<String, FieldValue>): String {
    val value = row.present(BackupFields.TITLE) ?: return ""
    return value.asText(max = MAX_ENTRY_TITLE, trim = true)
}

// Each trimmed, lower case, one leading # gone; repeats dropped; at most ten are left.
private fun tagsOf(row: Map<String, FieldValue>): List<String> {
    val tags = LinkedHashSet<String>()
    for (item in row.items(BackupFields.TAGS)) {
        val raw = (item as? FieldValue.Text)?.text ?: throw BadRow()
        val tag = raw.trimWhiteSpace().foldCase().removePrefix("#")
        required(TAG_WORD.matches(tag))
        tags.add(tag)
    }
    required(tags.size <= MAX_TAGS)
    return tags.toList()
}
