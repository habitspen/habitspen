package com.habitspen.core.data

import com.habitspen.core.database.DayNoteRow
import com.habitspen.core.database.EntryRow
import com.habitspen.core.database.GroupRow
import com.habitspen.core.database.HabitRow
import com.habitspen.core.database.JournalEntryRow
import com.habitspen.core.database.JournalPromptRow
import com.habitspen.core.database.JournalRow
import com.habitspen.core.database.RoutineRow
import com.habitspen.core.database.SyncKey
import com.habitspen.core.database.SyncedTable
import com.habitspen.core.database.UnsentRow
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.decodeScheduleJson
import com.habitspen.core.database.decodeStringListJson
import com.habitspen.core.database.encodeScheduleJson
import com.habitspen.core.database.encodeStringListJson
import com.habitspen.core.model.Mood
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeTags
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.GroupWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.SegmentWire
import com.habitspen.core.syncprotocol.WireRow

// The phone's rows as the server wants them, and the server's as the phone stores them (03 §2.3).

internal fun WireRow.key(): SyncKey = when (this) {
    is CategoryWire -> SyncKey(SyncedTable.ROUTINES, id)
    is GroupWire -> SyncKey(SyncedTable.GROUPS, id)
    is HabitWire -> SyncKey(SyncedTable.HABITS, id)
    is EntryWire -> SyncKey(table = SyncedTable.ENTRIES, id = habitId, day = day)
    is DayNoteWire -> SyncKey(SyncedTable.DAY_NOTES, day)
    is JournalWire -> SyncKey(SyncedTable.JOURNALS, id)
    is PromptWire -> SyncKey(SyncedTable.PROMPTS, id)
    is JournalEntryWire -> SyncKey(SyncedTable.JOURNAL_ENTRIES, id)
}

/** Stores the server's [row] in place of the phone's. */
internal fun WriteTx.putServerRow(row: WireRow) {
    when (row) {
        is CategoryWire -> routines.put(row = row.toRow(), dirty = false, known = true)
        is GroupWire -> groups.put(row = row.toRow(), dirty = false, known = true)
        is HabitWire -> habits.put(row = row.toRow(), dirty = false, known = true)
        is EntryWire -> entries.put(row = row.toRow(), dirty = false, known = true)
        is DayNoteWire -> dayNotes.put(row = row.toRow(), dirty = false, known = true)
        is JournalWire -> journals.put(row = row.toRow(), dirty = false, known = true)
        is PromptWire -> journalPrompts.put(row = row.toRow(), dirty = false, known = true)
        is JournalEntryWire -> journalEntries.put(row = row.toRow(), dirty = false, known = true)
    }
}

internal fun UnsentRow<RoutineRow>.toRoutineWire(): CategoryWire = CategoryWire(
    id = row.id,
    name = row.name,
    color = row.color,
    position = row.position,
    startTime = row.startTime,
    endTime = row.endTime,
    icon = row.icon,
    weekdays = row.weekdays,
    sound = row.sound,
    vibration = row.vibration,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<GroupRow>.toGroupWire(): GroupWire = GroupWire(
    id = row.id,
    name = row.name,
    position = row.position,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<HabitRow>.toHabitWire(): HabitWire = HabitWire(
    id = row.id,
    categoryId = row.categoryId,
    categoryIds = decodeStringListJson(row.categoryIds),
    groupId = row.groupId,
    name = row.name,
    description = row.description,
    kind = row.kind,
    weight = row.weight,
    schedule = decodeScheduleJson(row.schedule)
        .map { SegmentWire(start = it.start.toString(), weekdays = it.weekdays.bits) },
    reminderTime = row.reminderTime,
    color = row.color,
    icon = row.icon,
    tileSize = row.tileSize,
    position = row.position,
    startDate = row.startDate,
    archivedOn = row.archivedOn,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<EntryRow>.toEntryWire(): EntryWire = EntryWire(
    habitId = row.habitId,
    day = row.day,
    value = row.value,
    note = row.note,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<DayNoteRow>.toDayNoteWire(): DayNoteWire = DayNoteWire(
    day = row.day,
    note = row.note,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<JournalRow>.toJournalWire(): JournalWire = JournalWire(
    id = row.id,
    name = row.name,
    color = row.color,
    isMain = row.isMain,
    position = row.position,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<JournalPromptRow>.toPromptWire(): PromptWire = PromptWire(
    id = row.id,
    text = row.text,
    position = row.position,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

internal fun UnsentRow<JournalEntryRow>.toJournalEntryWire(): JournalEntryWire = JournalEntryWire(
    id = row.id,
    journalId = row.journalId,
    day = row.day,
    entryAt = row.entryAt,
    title = row.title,
    body = row.body,
    mood = row.mood,
    tags = decodeStringListJson(row.tags),
    habitId = row.habitId,
    categoryId = row.categoryId,
    promptText = row.promptText,
    sourceLabel = row.sourceLabel,
    updatedAt = row.updatedAt,
    deleted = row.deleted,
    known = known,
)

private fun CategoryWire.toRow(): RoutineRow = RoutineRow(
    id = id,
    name = name,
    color = color,
    position = position,
    startTime = startTime,
    endTime = endTime.takeIf { startTime != null },
    icon = icon,
    weekdays = weekdays,
    sound = sound,
    vibration = vibration,
    updatedAt = updatedAt,
    deleted = deleted,
)

private fun GroupWire.toRow(): GroupRow =
    GroupRow(id = id, name = name, position = position, updatedAt = updatedAt, deleted = deleted)

private fun HabitWire.toRow(): HabitRow = HabitRow(
    id = id,
    categoryId = routineIds().firstOrNull(),
    categoryIds = encodeStringListJson(routineIds()),
    groupId = groupId,
    name = name,
    description = description,
    kind = kind,
    weight = weight,
    schedule = encodeScheduleJson(schedule.mapNotNull(::segmentOf)),
    reminderTime = reminderTime,
    color = color,
    icon = icon,
    tileSize = tileSize,
    position = position,
    startDate = startDate,
    archivedOn = archivedOn,
    updatedAt = updatedAt,
    deleted = deleted,
)

/** Servers and rows from before a habit could be in several Routines name one. */
private fun HabitWire.routineIds(): List<String> =
    categoryIds.filter { it.isNotEmpty() }.distinct().ifEmpty { listOfNotNull(categoryId?.takeIf { it.isNotEmpty() }) }

private fun segmentOf(segment: SegmentWire): ScheduleSegment? =
    parseWireDay(segment.start)?.let { ScheduleSegment(start = it, weekdays = WeekdayMask(segment.weekdays)) }

private fun EntryWire.toRow(): EntryRow = EntryRow(
    habitId = habitId,
    day = day,
    value = value,
    note = note,
    updatedAt = updatedAt,
    deleted = deleted,
)

internal fun DayNoteWire.toRow(): DayNoteRow =
    DayNoteRow(day = day, note = note, updatedAt = updatedAt, deleted = deleted)

private fun JournalWire.toRow(): JournalRow = JournalRow(
    id = id,
    name = name,
    color = color,
    isMain = isMain,
    position = position,
    updatedAt = updatedAt,
    deleted = deleted,
)

private fun PromptWire.toRow(): JournalPromptRow =
    JournalPromptRow(id = id, text = text, position = position, updatedAt = updatedAt, deleted = deleted)

private fun JournalEntryWire.toRow(): JournalEntryRow = JournalEntryRow(
    id = id,
    journalId = journalId,
    day = day,
    entryAt = entryAt,
    title = title,
    body = body,
    mood = Mood.fromWire(mood)?.wire,
    tags = encodeStringListJson(normalizeTags(tags)),
    habitId = habitId,
    categoryId = categoryId,
    promptText = promptText,
    sourceLabel = sourceLabel,
    updatedAt = updatedAt,
    deleted = deleted,
)
