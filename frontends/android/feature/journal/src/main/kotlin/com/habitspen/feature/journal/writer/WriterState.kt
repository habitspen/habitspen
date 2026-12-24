package com.habitspen.feature.journal.writer

import androidx.compose.runtime.Immutable
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PaletteColor
import com.habitspen.core.model.PromptId
import com.habitspen.feature.journal.tab.LinkChoice
import com.habitspen.feature.journal.tab.LinkedName
import java.time.LocalDate

/** What is open above the toolbar. */
internal enum class WriterPanel { NONE, MORE, MOOD, LINK, PROMPT, JOURNAL, DATE }

/** A journal the entry can go in. */
@Immutable
internal data class WriterJournal(val id: JournalId, val name: String, val color: PaletteColor)

/** A prompt of the person's own. */
@Immutable
internal data class OwnPrompt(val id: PromptId, val text: String)

/** The *My prompts* sheet. */
@Immutable
internal data class PromptsSheet(
    val own: List<OwnPrompt>,
    val problem: WriteProblem? = null,
    /** Goes up with each prompt added, which empties the field. */
    val added: Int = 0,
)

/** Something to say in a toast. */
@Immutable
internal sealed interface WriterNotice {
    data object Saved : WriterNotice

    data object Updated : WriterNotice

    data object EmptyBody : WriterNotice

    data class TooLong(val count: Int) : WriterNotice

    data class Refused(val problem: WriteProblem) : WriterNotice

    data class Failed(val storageFull: Boolean) : WriterNotice
}

/** A [notice] with its number, so the same words can be said twice. */
@Immutable
internal data class WriterNoticed(val id: Int, val notice: WriterNotice)

/** Everything the writer shows (J-05, `stage-c-journal.md §7`). */
@Immutable
internal data class WriterUiState(
    /** False until the entry is read: the sheet is empty. */
    val isReady: Boolean = false,
    val isNew: Boolean = true,
    val day: LocalDate = LocalDate.ofEpochDay(0),
    val today: LocalDate = LocalDate.ofEpochDay(0),
    /** "Today, 8 Dec". */
    val dayLabel: String = "",
    /** When the entry was written, "09:54"; empty for a new one. */
    val time: String = "",
    val journals: List<WriterJournal> = emptyList(),
    val journal: WriterJournal? = null,
    val title: String = "",
    /** The text with its marks, as it is stored. */
    val body: String = "",
    val prompt: String = "",
    val mood: Mood? = null,
    val link: LinkedName? = null,
    /** The habits and Routines offered. */
    val links: List<LinkChoice> = emptyList(),
    /** Stored tags that aren't written in the text. */
    val tags: List<String> = emptyList(),
    /** Every prompt, from the one the list opens at. */
    val prompts: List<String> = emptyList(),
    val promptsSheet: PromptsSheet? = null,
    /** What wrote the entry, or empty. */
    val source: String = "",
    val panel: WriterPanel = WriterPanel.NONE,
    /** Changed: closing asks first. */
    val isDirty: Boolean = false,
    val asksToDiscard: Boolean = false,
    val isSaving: Boolean = false,
    val notice: WriterNoticed? = null,
    /** The sheet is to close. */
    val isDone: Boolean = false,
) {
    /** A mood, a link or a prompt is attached: the toolbar shows a dot. */
    val hasExtras: Boolean get() = mood != null || link != null || prompt.isNotEmpty()

    /** The link picked, if any. */
    val picked: JournalLink? get() = link?.link
}
