package com.habitspen.core.syncprotocol

/** One row of each table, small. */
internal object Samples {
    val category = CategoryWire(id = "r", name = "Morning", updatedAt = 1)
    val group = GroupWire(id = "g", name = "Health", updatedAt = 1)
    val habit = HabitWire(
        id = "h",
        name = "Read",
        kind = "check",
        schedule = listOf(SegmentWire(start = "2026-12-01", weekdays = 127)),
        startDate = "2026-12-01",
        updatedAt = 1,
    )
    val dayNote = DayNoteWire(day = "2026-12-01", note = "Rain", updatedAt = 1)
    val journal = JournalWire(id = "j", name = "Ideas", updatedAt = 1)
    val prompt = PromptWire(id = "p", text = "What went well?", updatedAt = 1)
    val journalEntry = JournalEntryWire(id = "e", day = "2026-12-01", entryAt = 5, body = "Walk", updatedAt = 1)

    fun entry(number: Int, note: String = ""): EntryWire =
        EntryWire(habitId = "h$number", day = "2026-12-01", value = 100, note = note, updatedAt = 1)

    val oneOfEach: List<WireRow> =
        listOf(category, group, habit, entry(0), dayNote, journal, prompt, journalEntry)
}
