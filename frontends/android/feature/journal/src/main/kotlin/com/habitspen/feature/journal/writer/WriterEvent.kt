package com.habitspen.feature.journal.writer

import com.habitspen.core.model.JournalId
import com.habitspen.core.model.JournalLink
import com.habitspen.core.model.Mood
import com.habitspen.core.model.PromptId
import java.time.LocalDate

/** What can happen in the writer. */
internal sealed interface WriterEvent {
    /** A change to the entry itself. */
    sealed interface Change : WriterEvent

    /** What is open around the entry. */
    sealed interface Around : WriterEvent

    /** What the ViewModel answers. */
    sealed interface Ask : WriterEvent

    data class Title(val title: String) : Change

    /** The text changed; [markdown] is its stored form. */
    data class Body(val markdown: String) : Change

    data class PickJournal(val journal: JournalId) : Change

    data class PickDay(val day: LocalDate) : Change

    data class PickMood(val mood: Mood?) : Change

    data class PickLink(val link: JournalLink?) : Change

    data class RemoveTag(val tag: String) : Change

    /** A tap on the prompt already taken removes it. */
    data class PickPrompt(val prompt: String) : Change

    data object RemovePrompt : Change

    data object Shuffle : Around

    /** Opens [panel]; the one already open closes. */
    data class Toggle(val panel: WriterPanel) : Around

    data object ClosePanel : Around

    data object OpenPrompts : Around

    data object ClosePrompts : Around

    data class AddPrompt(val text: String) : Ask

    data class DeletePrompt(val prompt: PromptId) : Ask

    data object Save : Ask

    /** The **Cancel** of the header. */
    data object Cancel : Ask

    /** Back, a swipe down or the scrim. */
    data object Back : Ask

    data object KeepEditing : Around

    data object Discard : Around

    data class NoticeShown(val id: Int) : Around
}
