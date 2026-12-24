package com.habitspen.feature.journal.tab

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.feature.journal.TODAY

/** An entry as a test shows it. */
internal fun card(
    id: String,
    preview: String = "Entry $id",
    title: String = "",
    prompt: String = "",
    mood: Mood? = null,
    habit: String? = null,
    source: String = "",
): EntryCard = EntryCard(
    id = JournalEntryId(id),
    time = "9:54",
    mood = mood,
    title = title,
    prompt = prompt,
    preview = preview,
    habit = habit,
    routine = null,
    tags = emptyList(),
    journalName = null,
    source = source,
)

private val entries = listOf(
    card("a", title = "A good morning", preview = "Up early, **ran** and read. #calm", mood = Mood.GOOD, habit = "Run"),
    card("b", prompt = "What went well today?", preview = "- The deep work block\n- Lunch outside", mood = Mood.GREAT),
    card("c", preview = "Slept badly, kept the day small.", mood = Mood.LOW, source = "Claude"),
)

/** Two days of entries with everything a row can carry. */
internal val journalSample: JournalUiState = JournalUiState(
    isReading = false,
    count = entries.size,
    days = listOf(
        JournalDay(
            day = TODAY,
            label = "Today",
            done = DayDone(percent = 80, complete = 4, due = 5),
            entries = entries.take(2),
        ),
        JournalDay(day = TODAY.minusDays(1), label = "Yesterday", done = null, entries = entries.drop(2)),
    ),
)

/** [count] entries on one day. */
internal fun longJournal(count: Int): JournalUiState = JournalUiState(
    isReading = false,
    count = count,
    days = listOf(
        JournalDay(day = TODAY, label = "Today", done = null, entries = (1..count).map { card("$it") }),
    ),
)

internal val journalChoices: List<JournalChoice> = listOf(
    JournalChoice(id = null, name = "", color = null, count = 13, selected = false),
    JournalChoice(id = JournalId("main"), name = "Journal", color = PaletteColor.ORANGE, count = 12, selected = false),
    JournalChoice(id = JournalId("work"), name = "Work", color = PaletteColor.BLUE, count = 1, selected = true),
)

internal val filterOptions: FilterOptions = FilterOptions(
    mood = Mood.GOOD,
    links = listOf(
        LinkChoice(JournalLink.ToHabit(HabitId("run")), "Run", ColorKey.ORANGE),
        LinkChoice(JournalLink.ToHabit(HabitId("read")), "Read 20 pages", ColorKey.BLUE),
    ),
    tags = listOf("calm", "deepwork", "evening"),
    tag = "calm",
)

internal val journalEditor: JournalEditorState = JournalEditorState(
    id = JournalId("work"),
    name = "Work",
    color = PaletteColor.BLUE,
    entries = 1,
)
