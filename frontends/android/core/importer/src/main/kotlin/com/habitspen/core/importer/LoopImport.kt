package com.habitspen.core.importer

import com.habitspen.core.domain.limits.MAX_DESCRIPTION
import com.habitspen.core.domain.limits.MAX_HABIT_NAME
import com.habitspen.core.model.BackupRecord
import com.habitspen.core.model.CountedThing
import com.habitspen.core.model.Entry
import com.habitspen.core.model.Habit
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.HabitKind
import com.habitspen.core.model.MissingData
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.foldCase
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import java.io.Reader
import java.time.LocalDate

private const val LABEL = "Loop Habit Tracker"

/** A Loop export has a column for every habit. */
internal const val LOOP_MAX_COLUMNS = 1_100

/** Enough of a cell for the longest thing Loop's files are read for. */
internal const val LOOP_MAX_CELL = 4_100

private const val META_MAX_COLUMNS = 64
private val DAY_SHAPE = Regex("""^\d{4}-\d{2}-\d{2}$""")

private class LoopMeta(val description: String, val kind: HabitKind)

private class LoopColumn(val index: Int, val name: String, val id: HabitId, val meta: LoopMeta?) {
    var firstDay: LocalDate? = null
    val kind: HabitKind get() = meta?.kind ?: HabitKind.CHECK
}

/**
 * Loop Habit Tracker (04b §5.6): `Checkmarks.csv`, one row a day and one column a habit, with
 * `Habits.csv` beside it for descriptions and kinds when it came in a ZIP.
 */
internal class LoopImport(private val sink: ImportSink, private val stamp: ImportStamp) {
    private var entries = 0
    private var skipped = 0

    fun read(checkmarks: Reader, habitsFile: Reader?, onRow: () -> Unit): ImportRead {
        val rows = CsvReader(checkmarks, maxColumns = LOOP_MAX_COLUMNS, maxCellChars = LOOP_MAX_CELL)
        val header = rows.nextRow()?.map { it.trimWhiteSpace() }
        var row = if (header == null) null else rows.nextRow()
        val problem = when {
            header == null || row == null -> ImportProblem.NoData(MissingData.CHECKMARK_ROWS)
            header.first().foldCase() != "date" -> ImportProblem.NotCheckmarks
            else -> null
        }
        if (problem != null) return refused(problem)
        val named = header.orEmpty().withIndex().drop(1).filter { it.value.isNotEmpty() }
        if (named.isEmpty()) return refused(ImportProblem.NoData(MissingData.LOOP_HABITS))
        if (named.size > ceilingOf(CountedThing.HABITS)) return refused(tooMany(CountedThing.HABITS))
        val meta = habitsFile?.let { readMeta(it, wanted = named.mapTo(HashSet()) { column -> column.value }) }
        val columns = named.map { LoopColumn(it.index, it.value, HabitId(stamp.newId()), meta?.get(it.value)) }
        while (row != null) {
            onRow()
            if (!take(row, columns)) return refused(tooMany(CountedThing.CHECK_INS))
            row = rows.nextRow()
        }
        columns.forEachIndexed { position, column -> sink.add(BackupRecord.OfHabit(habitOf(column, position))) }
        return ImportRead.Complete(label = LABEL, skippedRows = skipped)
    }

    // False when the file holds too many check-ins.
    private fun take(row: List<String>, columns: List<LoopColumn>): Boolean {
        val text = row.first().trimWhiteSpace()
        val day = csvDay(text, stamp.moment)
        if (day == null) {
            if (DAY_SHAPE.matches(text)) skipped++
            return true
        }
        for (column in columns) {
            val number = row.getOrNull(column.index)?.let { csvNumber(it.trimWhiteSpace()) }
            if (number != null && number >= 0) log(column, day, number)
            if (entries > ceilingOf(CountedThing.CHECK_INS)) return false
        }
        return true
    }

    private fun log(column: LoopColumn, day: LocalDate, number: Double) {
        val first = column.firstDay
        if (first == null || day.isBefore(first)) column.firstDay = day
        val value = when {
            column.kind == HabitKind.PERCENT -> percentOf(number)
            number > 0 -> FULL_VALUE
            else -> 0
        }
        // The last row for a day wins, as in today's app.
        val entry = Entry(habitId = column.id, day = day, value = value, updatedAt = stamp.now)
        if (sink.put(BackupRecord.OfEntry(entry))) entries++
    }

    private fun habitOf(column: LoopColumn, position: Int): Habit {
        val start = column.firstDay ?: stamp.today
        return Habit(
            id = column.id,
            name = column.name.takeCodePoints(MAX_HABIT_NAME),
            kind = column.kind,
            startDate = start,
            schedule = listOf(ScheduleSegment(start = start, weekdays = WeekdayMask.EVERY_DAY)),
            description = column.meta?.description.orEmpty(),
            position = position,
            updatedAt = stamp.now,
        )
    }

    private fun readMeta(source: Reader, wanted: Set<String>): Map<String, LoopMeta> {
        val rows = CsvReader(source, maxColumns = META_MAX_COLUMNS, maxCellChars = LOOP_MAX_CELL)
        val columns = columnsOf(rows.nextRow().orEmpty())
        val meta = HashMap<String, LoopMeta>()
        var row = rows.nextRow()
        while (row != null) {
            val name = columns.cell(row, "name").orEmpty().trimWhiteSpace()
            if (name in wanted) meta[name] = metaOf(columns, row)
            row = rows.nextRow()
        }
        return meta
    }

    private fun metaOf(columns: CsvColumns, row: List<String>): LoopMeta {
        val description = columns.cell(row, "description").orEmpty().trimWhiteSpace()
        val question = columns.cell(row, "question").orEmpty().trimWhiteSpace()
        val type = columns.cell(row, "type").orEmpty().trimWhiteSpace().foldCase()
        return LoopMeta(
            description = description.ifEmpty { question }.takeCodePoints(MAX_DESCRIPTION),
            kind = if (type == "1" || type == "numerical") HabitKind.PERCENT else HabitKind.CHECK,
        )
    }
}
