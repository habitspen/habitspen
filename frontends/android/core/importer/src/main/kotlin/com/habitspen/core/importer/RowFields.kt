package com.habitspen.core.importer

import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.Habit
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.Routine
import com.habitspen.core.model.normalizeTags
import com.habitspen.core.model.toWireTime

/** A row's fields in the order Flutter's `toJson` writes them. */
internal typealias Fields = LinkedHashMap<String, FieldValue>

private fun text(value: String?): FieldValue = if (value == null) FieldValue.Empty else FieldValue.Text(value)

private fun whole(value: Long): FieldValue = FieldValue.Number(value.toString())

private fun whole(value: Int): FieldValue = FieldValue.Number(value.toString())

private fun texts(values: List<String>): FieldValue = FieldValue.Items(values.map(FieldValue::Text))

// A change time a phone stored outside what the server takes is moved to the nearest allowed one.
private fun changed(updatedAt: Long, moment: BackupMoment): FieldValue =
    whole(updatedAt.coerceIn(minimumValue = EARLIEST_CHANGE_MS, maximumValue = moment.latestMillis))

private fun Fields.close(updatedAt: Long, moment: BackupMoment): Fields {
    put(BackupFields.UPDATED_AT, changed(updatedAt, moment))
    put(BackupFields.DELETED, FieldValue.Flag(false))
    return this
}

internal fun Routine.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.ID, text(id.value))
    put(BackupFields.NAME, text(name))
    put(BackupFields.COLOR, text(color.wire))
    put(BackupFields.POSITION, whole(position))
    put(BackupFields.START_TIME, text(time?.start?.toWireTime()))
    put(BackupFields.END_TIME, text(time?.end?.toWireTime()))
    put(BackupFields.ICON, text(icon.wire))
    put(BackupFields.WEEKDAYS, whole(ringDays.bits))
    put(BackupFields.SOUND, text(sound.wire))
    put(BackupFields.VIBRATION, text(vibration.wire))
}.close(updatedAt, moment)

internal fun Group.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.ID, text(id.value))
    put(BackupFields.NAME, text(name))
    put(BackupFields.POSITION, whole(position))
}.close(updatedAt, moment)

internal fun Habit.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.ID, text(id.value))
    put(BackupFields.ROUTINE_ID, text(routineIds.firstOrNull()?.value))
    put(BackupFields.ROUTINE_IDS, texts(routineIds.map { it.value }))
    put(BackupFields.GROUP_ID, text(groupId?.value))
    put(BackupFields.NAME, text(name))
    put(BackupFields.DESCRIPTION, text(description))
    put(BackupFields.KIND, text(kind.wire))
    put(BackupFields.WEIGHT, whole(importance.wire))
    put(BackupFields.SCHEDULE, scheduleValue())
    put(BackupFields.REMINDER_TIME, text(reminderTime?.toWireTime()))
    put(BackupFields.COLOR, text(color.wire))
    put(BackupFields.ICON, text(icon.wire))
    put(BackupFields.TILE_SIZE, text(tileSize.wire))
    put(BackupFields.POSITION, whole(position))
    put(BackupFields.START_DATE, text(startDate.toString()))
    put(BackupFields.ARCHIVED_ON, text(archivedOn?.toString()))
}.close(updatedAt, moment)

// No parts at all means every day from the start, and a file has to say so.
private fun Habit.scheduleValue(): FieldValue {
    val parts = schedule.map { it.start.toString() to it.weekdays.bits }
        .ifEmpty { listOf(startDate.toString() to EVERY_DAY_BITS) }
    return FieldValue.Items(
        parts.map { (start, weekdays) ->
            FieldValue.Members(linkedMapOf(BackupFields.START to text(start), BackupFields.WEEKDAYS to whole(weekdays)))
        },
    )
}

internal fun Entry.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.HABIT_ID, text(habitId.value))
    put(BackupFields.DAY, text(day.toString()))
    put(BackupFields.VALUE, whole(value))
    put(BackupFields.NOTE, text(note))
}.close(updatedAt, moment)

internal fun DayNote.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.DAY, text(day.toString()))
    put(BackupFields.NOTE, text(note))
}.close(updatedAt, moment)

internal fun Journal.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.ID, text(id.value))
    put(BackupFields.NAME, text(name))
    put(BackupFields.COLOR, text(color.wire))
    put(BackupFields.IS_MAIN, FieldValue.Flag(isMain))
    put(BackupFields.POSITION, whole(position))
}.close(updatedAt, moment)

internal fun JournalEntry.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    val entryAtMillis = entryAt.toEpochMilli()
        .coerceIn(minimumValue = EARLIEST_ENTRY_MS, maximumValue = moment.latestMillis)
    put(BackupFields.ID, text(id.value))
    put(BackupFields.DAY, text(day.toString()))
    put(BackupFields.ENTRY_AT, whole(entryAtMillis))
    put(BackupFields.TITLE, text(title))
    put(BackupFields.BODY, text(body))
    put(BackupFields.JOURNAL_ID, text(journalId?.value))
    put(BackupFields.MOOD, text(mood?.wire))
    put(BackupFields.TAGS, texts(normalizeTags(tags)))
    put(BackupFields.HABIT_ID, text((link as? JournalLink.ToHabit)?.habitId?.value))
    put(BackupFields.ROUTINE_ID, text((link as? JournalLink.ToRoutine)?.routineId?.value))
    put(BackupFields.PROMPT_TEXT, text(promptText))
    put(BackupFields.SOURCE_LABEL, text(sourceLabel))
}.close(updatedAt, moment)

internal fun JournalPrompt.fields(moment: BackupMoment): Map<String, FieldValue> = Fields().apply {
    put(BackupFields.ID, text(id.value))
    put(BackupFields.TEXT, text(this@fields.text))
    put(BackupFields.POSITION, whole(position))
}.close(updatedAt, moment)

private const val EVERY_DAY_BITS = 127
