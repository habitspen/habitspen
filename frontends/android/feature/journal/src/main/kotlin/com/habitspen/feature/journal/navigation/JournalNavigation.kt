package com.habitspen.feature.journal.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.journal.R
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
    /** Journal of a new entry, or null for the one in view. */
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

/**
 * Makes the Journal's state holders. The Journal itself comes with the next parts of Stage C, which
 * need [store] and [clock].
 */
// Reason: the app builds against this signature now; the screens that use both arrive later.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
public fun journalViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory { }

/** The Journal tab. */
// Reason: the signature the app calls; the screen that uses these arrives with the next part.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
@Composable
public fun JournalTab(
    factory: ViewModelProvider.Factory,
    links: JournalLinks,
    isShown: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(start = HpSpace.TAB_PADDING, end = HpSpace.TAB_PADDING, top = HpSpace.TAB_TOP_PADDING)
            .padding(bottom = bottomInset),
        verticalArrangement = Arrangement.spacedBy(HpSpace.L),
    ) {
        HpTabHeader(title = { HpPageTitle(title = stringResource(R.string.journal_title)) })
        NotYet()
    }
}

/** The Journal's sheets and dialogs. The app draws this over the tab bar. */
// Reason: the signature the app calls; the sheets arrive with the next part.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
@Composable
public fun JournalOverlay(factory: ViewModelProvider.Factory, links: JournalLinks) {
    // Nothing to draw yet.
}

/**
 * The feature's entries: the writer. [sheet] marks it as a sheet and [onDone] closes it.
 */
// Reason: the signature the app calls; the writer that uses these arrives with the next part.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
public fun EntryProviderScope<NavKey>.journalEntries(
    store: HabitStore,
    clock: Clock,
    sheet: Map<String, Any>,
    onToast: (ToastWords) -> Unit,
    onDone: () -> Unit,
) {
    entry<JournalWriterKey>(metadata = sheet) {
        NotYet(Modifier.fillMaxWidth().navigationBarsPadding().padding(HpSpace.XL))
    }
}

@Composable
private fun NotYet(modifier: Modifier = Modifier) {
    BasicText(
        text = stringResource(R.string.journal_not_yet),
        modifier = modifier,
        style = HpType.body().copy(color = HpTheme.colors.muted),
    )
}
