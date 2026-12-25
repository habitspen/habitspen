package com.habitspen.feature.journal.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.ui.OnNewNumber
import com.habitspen.core.ui.TALL_SHEET_METADATA
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.journal.sheets.JournalSheets
import com.habitspen.feature.journal.sheets.SheetLinks
import com.habitspen.feature.journal.tab.JournalActions
import com.habitspen.feature.journal.tab.JournalContent
import com.habitspen.feature.journal.tab.JournalEvent
import com.habitspen.feature.journal.tab.JournalViewModel
import com.habitspen.feature.journal.tab.noticeWords
import com.habitspen.feature.journal.writer.WriterScreen
import com.habitspen.feature.journal.writer.WriterViewModel
import kotlinx.serialization.Serializable
import java.time.Clock

/** The screens the Journal puts on the back stack (ADR 0005). */
public sealed interface JournalKey : NavKey

/**
 * The writer, a sheet: a new entry, or the one with [entryId]. The other three say where a new one
 * belongs.
 */
@Serializable
public data class JournalWriterKey(
    /** Entry to edit, or null for a new one. */
    val entryId: String? = null,
    /** Day of a new entry (`YYYY-MM-DD`), or null for today. */
    val day: String? = null,
    /** Journal of a new entry, or null for the main one. */
    val journalId: String? = null,
    /** Habit a new entry is linked to, or null. */
    val habitId: String? = null,
) : JournalKey

/** Where the Journal leads, and where its messages go. */
public data class JournalLinks(
    /** Opens the writer. */
    val onWrite: (JournalWriterKey) -> Unit,
    /** Opens a habit's page. */
    val onOpenHabit: (String) -> Unit,
    /** Shows a toast. */
    val onToast: (ToastWords) -> Unit,
)

/** Makes the tab's state holder; [JournalTab] and [JournalOverlay] under one owner share it. */
public fun journalViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory {
    initializer { JournalViewModel(store = store, clock = clock, saved = createSavedStateHandle()) }
}

/** The Journal tab. An empty search closes when it stops being [isShown]. */
@Composable
public fun JournalTab(
    factory: ViewModelProvider.Factory,
    links: JournalLinks,
    isShown: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val model: JournalViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(isShown) {
        if (!isShown) model.onEvent(JournalEvent.LeftTab)
    }
    JournalContent(
        state = state,
        onEvent = model::onEvent,
        actions = rememberActions(links),
        bottomInset = bottomInset,
        modifier = modifier,
    )
}

/** One set of actions for the tab's life: a new one each time would compose every row again (S3). */
@Composable
private fun rememberActions(links: JournalLinks): JournalActions {
    val latest by rememberUpdatedState(links)
    return remember {
        JournalActions(onWrite = { latest.onWrite(JournalWriterKey(journalId = it?.value)) })
    }
}

/**
 * The Journal's sheets and dialogs, and its messages. The app draws this over the tab bar. Each new
 * number in [closeSheets] closes what is open, when the app goes somewhere else.
 */
@Composable
public fun JournalOverlay(factory: ViewModelProvider.Factory, links: JournalLinks, closeSheets: Int = 0) {
    val model: JournalViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    OnNewNumber(closeSheets) { model.onEvent(JournalEvent.CloseSheet) }
    val noticed = state.notice
    if (noticed != null) {
        val words = noticeWords(noticed.notice) { model.onEvent(JournalEvent.UndoDelete(it)) }
        LaunchedEffect(noticed.id) {
            links.onToast(words)
            model.onEvent(JournalEvent.NoticeShown(noticed.id))
        }
    }
    JournalSheets(
        state = state,
        onEvent = model::onEvent,
        links = SheetLinks(
            onEdit = { links.onWrite(JournalWriterKey(entryId = it.value)) },
            onOpenHabit = { links.onOpenHabit(it.value) },
        ),
    )
}

/** The feature's entries: the writer. [sheet] marks it as a sheet and [onDone] closes it. */
public fun EntryProviderScope<NavKey>.journalEntries(
    store: HabitStore,
    clock: Clock,
    sheet: Map<String, Any>,
    onToast: (ToastWords) -> Unit,
    onDone: () -> Unit,
) {
    // The writer draws its own header at the very top of its sheet.
    entry<JournalWriterKey>(metadata = sheet + (TALL_SHEET_METADATA to true)) { key ->
        val model = viewModel { WriterViewModel(store, clock, key, createSavedStateHandle()) }
        WriterScreen(model = model, onToast = onToast, onDone = onDone)
    }
}
