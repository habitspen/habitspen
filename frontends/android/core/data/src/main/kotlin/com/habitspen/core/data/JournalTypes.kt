package com.habitspen.core.data

import com.habitspen.core.model.JournalEntryId
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import java.time.Instant
import java.time.LocalDate

/** A new journal entry, with Flutter's defaults for what isn't given. */
public data class NewJournalEntry(
    /** The day it is about. */
    val day: LocalDate,
    /** What was written, marks included. */
    val body: String,
    /** Its title, possibly empty. */
    val title: String = "",
    /** Its journal; none is the main journal. */
    val journal: JournalId? = null,
    /** How it felt, if that was said. */
    val mood: Mood? = null,
    /** Tags beside those written in the text. */
    val tags: List<String> = emptyList(),
    /** The habit or routine it is linked to. */
    val link: JournalLink? = null,
    /** The question it answers. */
    val promptText: String = "",
)

/**
 * What the writer changed; a `null` field stays as it is stored. Who added an entry through an
 * assistant and when it was first written never change.
 */
public data class JournalEntryEdit(
    /** New day. */
    val day: Change<LocalDate>? = null,
    /** New title, possibly empty. */
    val title: Change<String>? = null,
    /** New text. */
    val body: Change<String>? = null,
    /** New journal; `Change(null)` is the main journal. */
    val journal: Change<JournalId?>? = null,
    /** New mood, or `Change(null)` for none. */
    val mood: Change<Mood?>? = null,
    /** New tags beside those written in the text. */
    val tags: Change<List<String>>? = null,
    /** New link, or `Change(null)` for none. */
    val link: Change<JournalLink?>? = null,
    /** New question. */
    val promptText: Change<String>? = null,
)

/** One entry as a list shows it: without the whole of its text. */
public data class JournalRow(
    /** The entry. */
    val id: JournalEntryId,
    /** Its journal; an entry from before there were journals belongs to the main one. */
    val journal: JournalId?,
    /** Its day. */
    val day: LocalDate,
    /** When it was written. */
    val entryAt: Instant,
    /** Its title, possibly empty. */
    val title: String,
    /** The start of its text, marks included. */
    val preview: String,
    /** Whether [preview] leaves some of the text out. */
    val isCut: Boolean,
    /** How it felt, if that was said. */
    val mood: Mood?,
    /** Its tags: those in the text, then the others. */
    val tags: List<String>,
    /** The tags that aren't in the text, which a card shows by themselves. */
    val tagsNotInBody: List<String>,
    /** The habit or routine it is linked to. */
    val link: JournalLink?,
    /** The question it answers, or empty. */
    val promptText: String,
    /** *"Added via …"* for an entry an assistant wrote, or empty. */
    val sourceLabel: String,
)
