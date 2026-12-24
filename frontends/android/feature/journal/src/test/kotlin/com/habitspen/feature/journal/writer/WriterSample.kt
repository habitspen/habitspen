package com.habitspen.feature.journal.writer

import com.habitspen.core.model.ColorKey
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.RoutineId
import com.habitspen.feature.journal.TODAY
import com.habitspen.feature.journal.tab.LinkChoice
import com.habitspen.feature.journal.tab.LinkedName

private val main = WriterJournal(JournalId("main"), "My Journal", PaletteColor.ORANGE)
private val work = WriterJournal(JournalId("work"), "Work", PaletteColor.BLUE)

private val run = LinkChoice(JournalLink.ToHabit(HabitId("run")), "Run", ColorKey.ORANGE)

private val writerLinks = listOf(
    run,
    LinkChoice(JournalLink.ToHabit(HabitId("read")), "Read 20 pages", ColorKey.BLUE),
    LinkChoice(JournalLink.ToRoutine(RoutineId("morning")), "Morning", ColorKey.GREEN),
)

private val prompts = listOf(
    "What went well today?",
    "What is on your mind right now?",
    "What would make tomorrow a little easier than today was?",
    "Who helped you today?",
    "What did you learn?",
    "What are you putting off, and why?",
)

/** A new entry, nothing written yet. */
internal val newEntry = WriterUiState(
    isReady = true,
    day = TODAY,
    today = TODAY,
    dayLabel = "Today, 23 Dec",
    journals = listOf(main, work),
    journal = main,
    links = writerLinks,
    prompts = prompts,
)

/** An entry being edited, with everything attached. */
internal val fullEntry = newEntry.copy(
    isNew = false,
    time = "09:54",
    journal = work,
    title = "A slow start that turned out well",
    body = "Walked **before** work and *kept* the phone __away__. #calm\n- read ten pages\n- called home",
    prompt = "What went well today?",
    mood = Mood.GREAT,
    link = LinkedName(run.link, run.name, run.color),
    tags = listOf("morning"),
    source = "Claude",
    isDirty = true,
)

internal val ownPrompts = PromptsSheet(
    own = listOf(
        OwnPrompt(PromptId("a"), "What made you laugh?"),
        OwnPrompt(PromptId("b"), "Which one thing would you do again tomorrow, if you could only pick one?"),
    ),
)
