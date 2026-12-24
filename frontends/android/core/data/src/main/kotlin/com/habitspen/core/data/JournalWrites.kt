package com.habitspen.core.data

import com.habitspen.core.database.JournalEntryRow
import com.habitspen.core.database.JournalPromptRow
import com.habitspen.core.database.JournalRow
import com.habitspen.core.database.WriteGate
import com.habitspen.core.database.WriteTx
import com.habitspen.core.database.toHabit
import com.habitspen.core.domain.limits.MAX_PROMPT_TEXT
import com.habitspen.core.domain.limits.checkEditJournalEntry
import com.habitspen.core.domain.limits.checkNewJournal
import com.habitspen.core.domain.limits.checkNewJournalEntry
import com.habitspen.core.domain.limits.checkNewPrompt
import com.habitspen.core.domain.limits.checkRenameJournal
import com.habitspen.core.domain.limits.nextPosition
import com.habitspen.core.domain.limits.nextStamp
import com.habitspen.core.model.Journal
import com.habitspen.core.model.JournalEntry
import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.JournalPrompt
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.core.model.mergeEntryTags
import com.habitspen.core.model.takeCodePoints
import com.habitspen.core.model.trimWhiteSpace
import java.time.Clock
import java.time.Instant
import java.time.LocalDate

/**
 * The writes on journals, their entries and the person's own prompts (`stage-c.md §3.2`; Flutter
 * `Repository`, the journal part). Every check runs inside the write's own transaction.
 */
public class JournalWrites internal constructor(
    private val gate: WriteGate,
    private val clock: Clock,
    private val newId: () -> String,
) {
    /** Makes a journal behind the others. */
    public suspend fun addJournal(name: String, color: PaletteColor = PaletteColor.ORANGE): WriteResult<Journal> =
        gate.tryTurn {
            val live = reads.journals()
            val refusal = checkNewJournal(
                name = name,
                liveJournals = live.size,
                storedJournalRows = reads.journal.storedJournalRows(),
            )
            if (refusal != null) return@tryTurn WriteResult.Refused(refusal)
            val journal = Journal(
                id = JournalId(newId()),
                name = name.trimWhiteSpace(),
                color = color,
                position = nextPosition(live.map { it.position }),
                updatedAt = stampAfter(previous = null),
            )
            journals.put(journal = journal, dirty = true)
            WriteResult.Saved(journal)
        }.toWriteResult()

    /** Saves a journal's name and colour. */
    public suspend fun saveJournal(id: JournalId, name: String, color: PaletteColor): WriteResult<Journal> =
        gate.tryTurn {
            val stored = liveJournal(id) ?: return@tryTurn WriteResult.Gone
            val problem = checkRenameJournal(name)
            if (problem != null) return@tryTurn WriteResult.Refused(problem)
            val edited = stored.copy(name = name.trimWhiteSpace(), color = color)
            if (edited == stored) return@tryTurn WriteResult.Saved(stored)
            val saved = edited.copy(updatedAt = stampAfter(stored.updatedAt))
            journals.put(journal = saved, dirty = true)
            WriteResult.Saved(saved)
        }.toWriteResult()

    /**
     * Deletes a journal and its entries in one transaction. The main journal stays: no screen may
     * ask for it, so asking is a programming error.
     */
    public suspend fun deleteJournal(id: JournalId): WriteResult<Journal> = gate.tryTurn {
        val stored = liveJournal(id) ?: return@tryTurn WriteResult.Gone
        check(!stored.isMain) { "The main journal can't be deleted" }
        journals.put(row = JournalRow.deletion(id, stampAfter(stored.updatedAt)), dirty = true)
        journalEntries.deleteAllOf(id)
        WriteResult.Saved(stored)
    }.toWriteResult()

    /** Writes a new entry, timed now. */
    public suspend fun addEntry(new: NewJournalEntry): WriteResult<JournalEntry> = gate.tryTurn {
        val refusal = checkNewJournalEntry(
            title = new.title,
            body = new.body,
            entriesOnDay = reads.journal.entryCountOn(new.day),
            totalEntries = reads.journal.entryCount(),
        )
        if (refusal != null) return@tryTurn WriteResult.Refused(refusal)
        val body = new.body.trimWhiteSpace()
        val entry = JournalEntry(
            id = JournalEntryId(newId()),
            journalId = journalFor(new.journal),
            day = new.day,
            entryAt = Instant.ofEpochMilli(clock.millis()),
            body = body,
            title = new.title.trimWhiteSpace(),
            mood = new.mood,
            tags = mergeEntryTags(body, new.tags),
            link = kept(new.link),
            promptText = promptOf(new.promptText),
            updatedAt = stampAfter(previous = null),
        )
        journalEntries.put(entry = entry, dirty = true)
        WriteResult.Saved(entry)
    }.toWriteResult()

    /** Saves what the writer changed in an entry. */
    public suspend fun saveEntry(id: JournalEntryId, edit: JournalEntryEdit): WriteResult<JournalEntry> = gate.tryTurn {
        val stored = reads.journalEntry(id) ?: return@tryTurn WriteResult.Gone
        val day = edit.day?.to ?: stored.day
        val title = edit.title?.to ?: stored.title
        val body = edit.body?.to ?: stored.body
        val refusal = checkEditJournalEntry(
            title = title,
            body = body,
            dayChanged = day != stored.day,
            entriesOnNewDay = reads.journal.entryCountOn(day),
        )
        if (refusal != null) return@tryTurn WriteResult.Refused(refusal)
        val edited = edited(stored = stored, edit = edit, day = day, title = title, body = body.trimWhiteSpace())
        if (edited == stored) return@tryTurn WriteResult.Saved(stored)
        val saved = edited.copy(updatedAt = stampAfter(stored.updatedAt))
        journalEntries.put(entry = saved, dirty = true)
        WriteResult.Saved(saved)
    }.toWriteResult()

    /** Deletes an entry at once and hands back what it was, for Undo. */
    public suspend fun deleteEntry(id: JournalEntryId): WriteResult<JournalEntry> = gate.tryTurn {
        val stored = reads.journalEntry(id) ?: return@tryTurn WriteResult.Gone
        val marker = JournalEntryRow.deletion(
            id = id,
            day = stored.day,
            entryAt = stored.entryAt,
            updatedAt = stampAfter(stored.updatedAt),
        )
        journalEntries.put(row = marker, dirty = true)
        WriteResult.Saved(stored)
    }.toWriteResult()

    /**
     * Undo of [deleteEntry]: the same record again, newer than the deletion. It held a place a
     * moment ago, so no limit is asked. Gone once its journal is.
     */
    public suspend fun bringBack(entry: JournalEntry): WriteResult<JournalEntry> = gate.tryTurn {
        val journal = entry.journalId
        if (journal != null && liveJournal(journal) == null) return@tryTurn WriteResult.Gone
        val deletedAt = journalEntries.find(entry.id)?.updatedAt ?: 0L
        val back = entry.copy(
            link = kept(entry.link),
            updatedAt = stampAfter(maxOf(a = deletedAt, b = entry.updatedAt)),
        )
        journalEntries.put(entry = back, dirty = true)
        WriteResult.Saved(back)
    }.toWriteResult()

    /** Keeps a question of the person's own. */
    public suspend fun addPrompt(text: String): WriteResult<JournalPrompt> = gate.tryTurn {
        val live = reads.prompts()
        val refusal = checkNewPrompt(text, live.size)
        if (refusal != null) return@tryTurn WriteResult.Refused(refusal)
        val prompt = JournalPrompt(
            id = PromptId(newId()),
            text = text.trimWhiteSpace(),
            position = nextPosition(live.map { it.position }),
            updatedAt = stampAfter(previous = null),
        )
        journalPrompts.put(prompt = prompt, dirty = true)
        WriteResult.Saved(prompt)
    }.toWriteResult()

    /** Deletes a question of the person's own. */
    public suspend fun deletePrompt(id: PromptId): WriteResult<JournalPrompt> = gate.tryTurn {
        val stored = reads.prompts().firstOrNull { it.id == id } ?: return@tryTurn WriteResult.Gone
        val marker = JournalPromptRow.deletion(id = id, updatedAt = stampAfter(stored.updatedAt))
        journalPrompts.put(row = marker, dirty = true)
        WriteResult.Saved(stored)
    }.toWriteResult()

    /** [stored] as [edit] leaves it, with the day, title and already trimmed body it was checked with. */
    private fun WriteTx.edited(
        stored: JournalEntry,
        edit: JournalEntryEdit,
        day: LocalDate,
        title: String,
        body: String,
    ): JournalEntry = stored.copy(
        day = day,
        title = title.trimWhiteSpace(),
        body = body,
        journalId = if (edit.journal == null) stored.journalId else journalFor(edit.journal.to),
        mood = if (edit.mood == null) stored.mood else edit.mood.to,
        tags = if (edit.tags == null) stored.tags else mergeEntryTags(body, edit.tags.to),
        link = kept(if (edit.link == null) stored.link else edit.link.to),
        promptText = edit.promptText?.let { promptOf(it.to) } ?: stored.promptText,
    )

    private fun stampAfter(previous: Long?): Long = nextStamp(nowMs = clock.millis(), previous = previous)

    private fun promptOf(text: String): String = text.trimWhiteSpace().takeCodePoints(MAX_PROMPT_TEXT)

    private fun WriteTx.liveJournal(id: JournalId): Journal? = reads.journals().firstOrNull { it.id == id }

    /** The journal asked for while it is there, else the main one. */
    private fun WriteTx.journalFor(wanted: JournalId?): JournalId? {
        val live = reads.journals()
        return (live.firstOrNull { it.id == wanted } ?: live.firstOrNull { it.isMain })?.id
    }

    /** The link while its habit or routine is there. */
    private fun WriteTx.kept(link: JournalLink?): JournalLink? = when (link) {
        null -> null
        is JournalLink.ToHabit -> link.takeIf { habits.findRow(it.habitId)?.toHabit() != null }
        is JournalLink.ToRoutine -> link.takeIf { wanted -> reads.routines().any { it.id == wanted.routineId } }
    }
}
