package com.habitspen.core.data

import com.habitspen.core.database.UnsentReads
import com.habitspen.core.database.UnsentRow
import com.habitspen.core.domain.limits.MAX_SCHEDULE_SEGMENTS
import com.habitspen.core.domain.scoring.shortenSchedule
import com.habitspen.core.model.ScheduleSegment
import com.habitspen.core.model.WeekdayMask
import com.habitspen.core.model.parseWireDay
import com.habitspen.core.syncprotocol.CategoryWire
import com.habitspen.core.syncprotocol.DayNoteWire
import com.habitspen.core.syncprotocol.EntryWire
import com.habitspen.core.syncprotocol.HabitWire
import com.habitspen.core.syncprotocol.JournalEntryWire
import com.habitspen.core.syncprotocol.JournalWire
import com.habitspen.core.syncprotocol.PromptWire
import com.habitspen.core.syncprotocol.SegmentWire
import com.habitspen.core.syncprotocol.WireJson
import com.habitspen.core.syncprotocol.WireRow
import kotlinx.serialization.KSerializer

/** A habit of an imported file whose days changed too many times for the server. */
internal class TooManyParts(habit: String) : RuntimeException(habit)

/**
 * Writes the body of `POST /import` from the stage's rows, one at a time (04c §6). Groups aren't in
 * it: the server's import doesn't know them, so the habits arrive ungrouped, as today.
 */
internal class ImportRequest(private val out: Appendable, private val stopIfCancelled: () -> Unit) {
    private var hasList = false
    private var isFirst = true

    fun write(rows: UnsentReads, mode: ImportMode) {
        val wire = if (mode == ImportMode.MERGE) "merge" else "replace"
        out.append("""{"mode":"$wire"""").append(',')
        list("categories", CategoryWire.serializer(), rows::routines) { it.toRoutineWire() }
        list("habits", HabitWire.serializer(), rows::habits) { it.toHabitWire().shortened() }
        list("entries", EntryWire.serializer(), { rows.entries(0, it) }) { it.toEntryWire() }
        list("day_notes", DayNoteWire.serializer(), rows::dayNotes) { it.toDayNoteWire() }
        list("journals", JournalWire.serializer(), rows::journals) { it.toJournalWire() }
        list("journal_entries", JournalEntryWire.serializer(), { rows.journalEntries(0, it) }) {
            it.toJournalEntryWire()
        }
        list("journal_prompts", PromptWire.serializer(), rows::prompts) { it.toPromptWire() }
        out.append('}')
    }

    private fun <T, W : WireRow> list(
        name: String,
        serializer: KSerializer<W>,
        each: ((UnsentRow<T>) -> Boolean) -> Unit,
        toWire: (UnsentRow<T>) -> W,
    ) {
        if (hasList) out.append(',')
        hasList = true
        out.append(""""$name":[""")
        isFirst = true
        each { row ->
            stopIfCancelled()
            if (!isFirst) out.append(',')
            isFirst = false
            out.append(WireJson.writing.encodeToString(serializer, toWire(row)))
            true
        }
        out.append(']')
    }

    private fun HabitWire.shortened(): HabitWire {
        val start = parseWireDay(startDate)
        if (schedule.size <= MAX_SCHEDULE_SEGMENTS || start == null) return this
        val parts = schedule.mapNotNull { part ->
            parseWireDay(part.start)?.let { ScheduleSegment(start = it, weekdays = WeekdayMask(part.weekdays)) }
        }
        val shorter = shortenSchedule(parts, start) ?: throw TooManyParts(name)
        return copy(schedule = shorter.map { SegmentWire(start = it.start.toString(), weekdays = it.weekdays.bits) })
    }
}
