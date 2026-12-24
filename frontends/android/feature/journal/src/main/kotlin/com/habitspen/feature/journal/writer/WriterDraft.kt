package com.habitspen.feature.journal.writer

import com.habitspen.core.data.Change
import com.habitspen.core.data.JournalEntryEdit
import com.habitspen.core.data.NewJournalEntry
import com.habitspen.core.data.Snapshot
import com.habitspen.core.domain.journal.richTextOf
import com.habitspen.core.domain.journal.toMarkdown
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.RoutineId
import com.habitspen.core.model.tagsNotInBody
import com.habitspen.core.model.trimWhiteSpace
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** What the writer holds of an entry; it is what survives Android closing the app. */
@Serializable
internal data class WriterDraft(
    val day: String,
    val journal: String? = null,
    val title: String = "",
    /** The text in its stored form. */
    val body: String = "",
    val mood: String? = null,
    val habit: String? = null,
    val routine: String? = null,
    val prompt: String = "",
    /** Tags beside those written in the text. */
    val tags: List<String> = emptyList(),
) {
    val link: JournalLink?
        get() = habit?.let { JournalLink.ToHabit(HabitId(it)) }
            ?: routine?.let { JournalLink.ToRoutine(RoutineId(it)) }

    fun linkedTo(link: JournalLink?): WriterDraft = copy(
        habit = (link as? JournalLink.ToHabit)?.habitId?.value,
        routine = (link as? JournalLink.ToRoutine)?.routineId?.value,
    )

    fun moodPicked(): Mood? = Mood.entries.firstOrNull { it.name == mood }

    /**
     * This as [snapshot] has it: a journal that is gone gives way to the main one, and a habit or
     * Routine that is gone is unlinked.
     */
    fun inStore(snapshot: Snapshot): WriterDraft {
        val journals = snapshot.journals
        val kept = journals.firstOrNull { it.id.value == journal }
            ?: journals.firstOrNull { it.isMain }
            ?: journals.firstOrNull()
        return copy(
            journal = kept?.id?.value,
            habit = habit?.takeIf { id -> snapshot.habits.any { it.id.value == id } },
            routine = routine?.takeIf { id -> snapshot.routines.any { it.id.value == id } },
        )
    }

    fun toNewEntry(): NewJournalEntry = NewJournalEntry(
        day = LocalDate.parse(day),
        body = body.trimWhiteSpace(),
        title = title.trimWhiteSpace(),
        journal = journal?.let(::JournalId),
        mood = moodPicked(),
        tags = tags,
        link = link,
        promptText = prompt,
    )

    /** What saving an entry opened as [opened] changes. A text left alone keeps its stored bytes. */
    fun toEdit(opened: WriterDraft): JournalEntryEdit = JournalEntryEdit(
        day = Change(LocalDate.parse(day)),
        title = Change(title.trimWhiteSpace()),
        body = if (body == opened.body) null else Change(body.trimWhiteSpace()),
        journal = Change(journal?.let(::JournalId)),
        mood = Change(moodPicked()),
        tags = Change(tags),
        link = Change(link),
        promptText = Change(prompt),
    )
}

/** An entry as the writer opens it. */
internal fun JournalEntry.toDraft(): WriterDraft = WriterDraft(
    day = day.toString(),
    journal = journalId?.value,
    title = title,
    // As the field will write it back, so that opening it is no change.
    body = richTextOf(body).toMarkdown(),
    mood = mood?.name,
    prompt = promptText,
    tags = tagsNotInBody(this),
).linkedTo(link)
