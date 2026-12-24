package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_DESCRIPTION
import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.domain.limits.MAX_JOURNAL_NAME
import com.habitspen.core.domain.limits.MAX_NOTE
import com.habitspen.core.domain.limits.MAX_PROMPT_TEXT
import com.habitspen.core.domain.limits.MAX_ROUTINE_NAME
import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.DayNote
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Group
import com.habitspen.core.model.GroupId
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.IconKey
import com.habitspen.core.model.Importance
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.Routine
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.RoutineSound
import com.habitspen.core.model.RoutineTime
import com.habitspen.core.model.RoutineVibration
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.TileSize
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.normalizeRoutineIds

private val WEEKDAY_BITS = 1..127
private val RING_BITS = 0..127
private val VALUES = 0..100
private val WEIGHTS = 1..3
private const val EVERY_DAY_BITS = 127
private const val GROUP_NAME_MAX = 60

internal val ROUTINE_FIELDS: Set<String> = with(BackupFields) {
    setOf(ID, NAME, COLOR, POSITION, START_TIME, END_TIME, ICON, WEEKDAYS, SOUND, VIBRATION, UPDATED_AT, DELETED)
}

internal val GROUP_FIELDS: Set<String> = with(BackupFields) { setOf(ID, NAME, POSITION, UPDATED_AT, DELETED) }

internal val HABIT_FIELDS: Set<String> = with(BackupFields) {
    setOf(
        ID, ROUTINE_ID, ROUTINE_IDS, GROUP_ID, NAME, DESCRIPTION, KIND, WEIGHT, SCHEDULE, REMINDER_TIME,
        COLOR, ICON, TILE_SIZE, POSITION, START_DATE, ARCHIVED_ON, UPDATED_AT, DELETED,
    )
}

internal val ENTRY_FIELDS: Set<String> = with(BackupFields) {
    setOf(HABIT_ID, DAY, VALUE, NOTE, UPDATED_AT, DELETED)
}

internal val DAY_NOTE_FIELDS: Set<String> = with(BackupFields) { setOf(DAY, NOTE, UPDATED_AT, DELETED) }

internal val JOURNAL_FIELDS: Set<String> = with(BackupFields) {
    setOf(ID, NAME, COLOR, IS_MAIN, POSITION, UPDATED_AT, DELETED)
}

internal val PROMPT_FIELDS: Set<String> = with(BackupFields) { setOf(ID, TEXT, POSITION, UPDATED_AT, DELETED) }

internal fun routineOf(row: Map<String, FieldValue>, moment: BackupMoment): Routine {
    val start = row.clockTime(BackupFields.START_TIME)
    val end = row.clockTime(BackupFields.END_TIME)
    return Routine(
        id = RoutineId(row.id()),
        name = row.name(BackupFields.NAME, MAX_ROUTINE_NAME),
        color = row.oneOf(BackupFields.COLOR, ::colorOf, fallback = ColorKey.GRAY),
        position = row.position(),
        time = start?.let { RoutineTime(start = it, end = end) },
        icon = row.oneOf(BackupFields.ICON, ::routineIconOf, fallback = IconKey.AUTOMATIC),
        ringDays = WeekdayMask(row.whole(BackupFields.WEEKDAYS, RING_BITS, fallback = EVERY_DAY_BITS)),
        sound = row.oneOf(BackupFields.SOUND, ::soundOf, fallback = RoutineSound.CHIME),
        vibration = row.oneOf(BackupFields.VIBRATION, ::vibrationOf, fallback = RoutineVibration.PULSE),
        updatedAt = row.changedAt(moment),
    )
}

internal fun groupOf(row: Map<String, FieldValue>, moment: BackupMoment): Group = Group(
    id = GroupId(row.id()),
    name = row.name(BackupFields.NAME, GROUP_NAME_MAX),
    position = row.position(),
    updatedAt = row.changedAt(moment),
)

internal fun habitOf(row: Map<String, FieldValue>, moment: BackupMoment): Habit {
    val listed = row.items(BackupFields.ROUTINE_IDS).map { it.asText().also { id -> required(isWireId(id)) } }
    val routineIds = normalizeRoutineIds(listed, row.optionalId(BackupFields.ROUTINE_ID))
    val startDate = row.pastDay(BackupFields.START_DATE, moment)
    val archivedOn = row.present(BackupFields.ARCHIVED_ON)?.asDay()
    required(archivedOn == null || !archivedOn.isBefore(startDate))
    return Habit(
        id = HabitId(row.id()),
        name = row.name(BackupFields.NAME, MAX_HABIT_NAME),
        kind = row.oneOf(BackupFields.KIND, ::kindOf),
        startDate = startDate,
        schedule = scheduleOf(row),
        routineIds = routineIds,
        groupId = row.optionalId(BackupFields.GROUP_ID)?.let(::GroupId),
        description = row.text(BackupFields.DESCRIPTION, MAX_DESCRIPTION, fallback = ""),
        importance = Importance.fromWire(row.whole(BackupFields.WEIGHT, WEIGHTS, fallback = Importance.MEDIUM.wire)),
        reminderTime = row.clockTime(BackupFields.REMINDER_TIME),
        color = row.oneOf(BackupFields.COLOR, ::colorOf, fallback = ColorKey.BLUE),
        icon = row.oneOf(BackupFields.ICON, ::habitIconOf, fallback = IconKey.AUTOMATIC),
        tileSize = row.oneOf(BackupFields.TILE_SIZE, ::tileSizeOf, fallback = TileSize.COMPACT),
        position = row.position(),
        archivedOn = archivedOn,
        updatedAt = row.changedAt(moment),
    )
}

// In date order, one part per start day (the last listed wins), as the server stores it.
private fun scheduleOf(row: Map<String, FieldValue>): List<ScheduleSegment> {
    val parts = row.items(BackupFields.SCHEDULE)
    required(parts.isNotEmpty())
    val byStart = HashMap<java.time.LocalDate, ScheduleSegment>(parts.size)
    for (part in parts) {
        val members = (part as? FieldValue.Members)?.members ?: throw BadRow()
        val start = members.present(BackupFields.START).asDay()
        val weekdays = members.whole(BackupFields.WEEKDAYS, WEEKDAY_BITS)
        byStart[start] = ScheduleSegment(start = start, weekdays = WeekdayMask(weekdays))
    }
    return byStart.values.sortedBy { it.start }
}

internal fun entryOf(row: Map<String, FieldValue>, moment: BackupMoment): Entry = Entry(
    habitId = HabitId(row.id(BackupFields.HABIT_ID)),
    day = row.pastDay(BackupFields.DAY, moment),
    value = row.whole(BackupFields.VALUE, VALUES),
    note = row.text(BackupFields.NOTE, MAX_NOTE, fallback = ""),
    updatedAt = row.changedAt(moment),
)

internal fun dayNoteOf(row: Map<String, FieldValue>, moment: BackupMoment): DayNote = DayNote(
    day = row.pastDay(BackupFields.DAY, moment),
    note = row.text(BackupFields.NOTE, MAX_NOTE, fallback = ""),
    updatedAt = row.changedAt(moment),
)

internal fun journalOf(row: Map<String, FieldValue>, moment: BackupMoment): Journal = Journal(
    id = JournalId(row.id()),
    name = row.name(BackupFields.NAME, MAX_JOURNAL_NAME),
    color = row.oneOf(BackupFields.COLOR, ::journalColorOf, fallback = PaletteColor.ORANGE),
    isMain = row.flag(BackupFields.IS_MAIN),
    position = row.position(),
    updatedAt = row.changedAt(moment),
)

internal fun promptOf(row: Map<String, FieldValue>, moment: BackupMoment): JournalPrompt = JournalPrompt(
    id = PromptId(row.id()),
    text = row.name(BackupFields.TEXT, MAX_PROMPT_TEXT),
    position = row.position(),
    updatedAt = row.changedAt(moment),
)

// The words a file may use are exactly the stored ones: no folding, unlike what the screens accept.
private fun colorOf(word: String): ColorKey? = ColorKey.entries.firstOrNull { it.wire == word }

private fun journalColorOf(word: String): PaletteColor? = PaletteColor.entries.firstOrNull { it.wire == word }

private fun kindOf(word: String): HabitKind? = HabitKind.entries.firstOrNull { it.wire == word }

private fun tileSizeOf(word: String): TileSize? = TileSize.entries.firstOrNull { it.wire == word }

private fun soundOf(word: String): RoutineSound? = RoutineSound.entries.firstOrNull { it.wire == word }

private fun vibrationOf(word: String): RoutineVibration? = RoutineVibration.entries.firstOrNull { it.wire == word }

private fun habitIconOf(word: String): IconKey? = IconKey(word).takeIf { word.isEmpty() || it.isHabitIcon }

private fun routineIconOf(word: String): IconKey? = IconKey(word).takeIf { word.isEmpty() || it.isRoutineIcon }
