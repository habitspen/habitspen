package com.habitspen.feature.journal.writer

import com.habitspen.core.data.Snapshot
import com.habitspen.core.model.BUILT_IN_PROMPTS
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.entryTime
import com.habitspen.core.model.journalDayLabel
import com.habitspen.feature.journal.tab.LinkChoice
import com.habitspen.feature.journal.tab.LinkedName
import java.time.Clock
import java.time.LocalDate

/** What the writer shows of its [session]; nothing until the entry is read. */
internal fun writerState(snapshot: Snapshot?, session: WriterSession, isNew: Boolean, clock: Clock): WriterUiState {
    val draft = session.draft
    val opened = session.opened
    if (snapshot == null || draft == null || opened == null) {
        return WriterUiState(isNew = isNew, isDone = session.isDone, notice = session.notice)
    }
    val now = draft.inStore(snapshot)
    val day = LocalDate.parse(now.day)
    val today = LocalDate.now(clock)
    val journals = snapshot.journals.map { WriterJournal(it.id, it.name, it.color) }
    val links = linkChoices(snapshot, now.link)
    return WriterUiState(
        isReady = true,
        isNew = isNew,
        day = day,
        today = today,
        dayLabel = journalDayLabel(day, today),
        time = session.writtenAt?.let { entryTime(it, clock, padded = true) }.orEmpty(),
        journals = journals,
        journal = journals.firstOrNull { it.id.value == now.journal },
        title = now.title,
        body = now.body,
        prompt = now.prompt,
        mood = now.moodPicked(),
        link = links.firstOrNull { it.link == now.link }?.let { LinkedName(it.link, it.name, it.color) },
        links = links,
        tags = now.tags,
        prompts = rotated(allPrompts(snapshot), session.promptStart),
        promptsSheet = if (session.showsPrompts) {
            PromptsSheet(
                own = snapshot.prompts.map { OwnPrompt(it.id, it.text) },
                problem = session.promptProblem,
                added = session.promptsAdded,
            )
        } else {
            null
        },
        source = session.source,
        panel = session.panel,
        isDirty = now != opened.inStore(snapshot),
        asksToDiscard = session.asksToDiscard,
        isSaving = session.isSaving,
        notice = session.notice,
        isDone = session.isDone,
    )
}

/** The person's own prompts, then the built-in ones. */
internal fun allPrompts(snapshot: Snapshot): List<String> =
    snapshot.prompts.map { it.text } + BUILT_IN_PROMPTS.map { it.text }

private fun rotated(prompts: List<String>, start: Int): List<String> {
    if (prompts.isEmpty()) return prompts
    val first = start.mod(prompts.size)
    return prompts.subList(fromIndex = first, toIndex = prompts.size) + prompts.subList(fromIndex = 0, toIndex = first)
}

/** The habits that aren't archived, the one already linked, then the Routines. */
private fun linkChoices(snapshot: Snapshot, linked: JournalLink?): List<LinkChoice> {
    val habits = snapshot.habits.filter { !it.isArchived || linked == JournalLink.ToHabit(it.id) }
        .map { LinkChoice(JournalLink.ToHabit(it.id), it.name, it.color) }
    return habits + snapshot.routines.map { LinkChoice(JournalLink.ToRoutine(it.id), it.name, it.color) }
}
