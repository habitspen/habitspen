package com.habitspen.feature.journal.writer

import com.habitspen.core.domain.limits.WriteProblem
import java.time.Instant

/** What the writer holds beside the saved data. */
internal data class WriterSession(
    /** Null until the entry is read. */
    val draft: WriterDraft? = null,
    /** The draft as it opened. */
    val opened: WriterDraft? = null,
    /** When an entry that is edited was written. */
    val writtenAt: Instant? = null,
    val source: String = "",
    val panel: WriterPanel = WriterPanel.NONE,
    /** Where the list of prompts begins. */
    val promptStart: Int = 0,
    val showsPrompts: Boolean = false,
    val promptProblem: WriteProblem? = null,
    val promptsAdded: Int = 0,
    val asksToDiscard: Boolean = false,
    val isSaving: Boolean = false,
    val said: Int = 0,
    val notice: WriterNoticed? = null,
    val isDone: Boolean = false,
) {
    /** This with [notice] to be shown. */
    fun telling(notice: WriterNotice): WriterSession = copy(said = said + 1, notice = WriterNoticed(said + 1, notice))

    /** This with the draft changed by [change]. */
    fun editing(change: WriterDraft.() -> WriterDraft): WriterSession = copy(draft = draft?.change())

    /** This without [panel] if that is the one open. */
    private fun closing(panel: WriterPanel): WriterSession =
        if (this.panel == panel) copy(panel = WriterPanel.NONE) else this

    /** This after [event]; what an event asks of the ViewModel changes nothing here. */
    fun after(event: WriterEvent): WriterSession = when (event) {
        is WriterEvent.Change -> changed(event)
        is WriterEvent.Around -> around(event)
        is WriterEvent.Ask -> this
    }

    /** The entry changes, and the panel that was picked from closes. */
    private fun changed(event: WriterEvent.Change): WriterSession = when (event) {
        is WriterEvent.Title -> editing { copy(title = event.title) }

        is WriterEvent.Body -> editing { copy(body = event.markdown) }

        is WriterEvent.PickJournal -> editing { copy(journal = event.journal.value) }.closing(WriterPanel.JOURNAL)

        is WriterEvent.PickDay -> editing { copy(day = event.day.toString()) }.closing(WriterPanel.DATE)

        is WriterEvent.PickMood -> editing { copy(mood = event.mood?.name) }.closing(WriterPanel.MOOD)

        is WriterEvent.PickLink -> editing { linkedTo(event.link) }.closing(WriterPanel.LINK)

        is WriterEvent.RemoveTag -> editing { copy(tags = tags - event.tag) }

        is WriterEvent.PickPrompt ->
            editing { copy(prompt = if (prompt == event.prompt) "" else event.prompt) }.closing(WriterPanel.PROMPT)

        WriterEvent.RemovePrompt -> editing { copy(prompt = "") }
    }

    /** What happens around the entry: the panels, the sheets and the card. */
    private fun around(event: WriterEvent.Around): WriterSession = when (event) {
        WriterEvent.Shuffle -> copy(promptStart = promptStart + 1)
        is WriterEvent.Toggle -> copy(panel = if (panel == event.panel) WriterPanel.NONE else event.panel)
        WriterEvent.ClosePanel -> copy(panel = WriterPanel.NONE)
        WriterEvent.OpenPrompts -> copy(showsPrompts = true, promptProblem = null)
        WriterEvent.ClosePrompts -> copy(showsPrompts = false)
        WriterEvent.KeepEditing -> copy(asksToDiscard = false)
        WriterEvent.Discard -> copy(asksToDiscard = false, isDone = true)
        is WriterEvent.NoticeShown -> if (notice?.id == event.id) copy(notice = null) else this
    }
}
