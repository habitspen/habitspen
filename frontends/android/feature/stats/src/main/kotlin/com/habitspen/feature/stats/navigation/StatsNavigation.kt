package com.habitspen.feature.stats.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import com.habitspen.core.designsystem.controls.hpSideInsets
import com.habitspen.core.designsystem.theme.HpBackdropFill
import com.habitspen.core.designsystem.theme.HpPageTitle
import com.habitspen.core.designsystem.theme.HpSpace
import com.habitspen.core.designsystem.theme.HpTabHeader
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.designsystem.theme.HpType
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.page.BackPill
import com.habitspen.feature.stats.R
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate

/** The screens Stats puts on the back stack (ADR 0005). */
public sealed interface StatsKey : NavKey

/** Where a Habit page was opened from, which its way back names. */
public enum class BackTo {
    /** The Today tab. */
    TODAY,

    /** The Tiles tab. */
    TILES,

    /** The Stats tab. */
    STATS,

    /** The Journal tab. */
    JOURNAL,
}

/** The page of one habit. */
@Serializable
public data class HabitPageKey(
    /** The habit. */
    val habitId: String,
    /** Where it was opened from. */
    val from: BackTo,
) : StatsKey

/** Where the Stats tab leads. */
public data class StatsLinks(
    /** Opens a habit's page. */
    val onOpenHabit: (String) -> Unit,
    /** Opens a day on Today. */
    val onOpenDay: (LocalDate) -> Unit,
    /** Goes to the Tiles tab. */
    val onManageHabits: () -> Unit,
)

/** Where a Habit page leads, and where its messages go. */
public data class HabitPageLinks(
    /** Opens the habit's editor. */
    val onEdit: (String) -> Unit,
    /** Writes a Journal entry about the habit. */
    val onWrite: (habitId: String) -> Unit,
    /** Opens a Journal entry in the writer. */
    val onEditEntry: (String) -> Unit,
    /** Opens a day on Today. */
    val onOpenDay: (LocalDate) -> Unit,
    /** Shows a toast. */
    val onToast: (ToastWords) -> Unit,
)

/**
 * Makes the state holders of Stats. The screens come with the next parts of Stage C, which need
 * [store] and [clock].
 */
// Reason: the app builds against this signature now; the screens that use both arrive later.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
public fun statsViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory { }

/** The Stats tab. */
// Reason: the signature the app calls; the screen that uses these arrives with the next part.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
@Composable
public fun StatsTab(
    factory: ViewModelProvider.Factory,
    links: StatsLinks,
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
        HpTabHeader(title = { HpPageTitle(title = stringResource(R.string.stats_title)) })
        NotYet()
    }
}

/** The feature's entries: the Habit page. [onBack] closes it. */
// Reason: the signature the app calls; the page that uses these arrives with a later part.
@Suppress("UNUSED_PARAMETER", "UnusedParameter")
public fun EntryProviderScope<NavKey>.habitPageEntries(
    store: HabitStore,
    clock: Clock,
    links: HabitPageLinks,
    onBack: () -> Unit,
) {
    entry<HabitPageKey> { key -> EmptyHabitPage(from = key.from, onBack = onBack) }
}

@Composable
private fun EmptyHabitPage(from: BackTo, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        HpBackdropFill()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .hpSideInsets()
                .padding(horizontal = HpSpace.TAB_PADDING, vertical = HpSpace.L),
            verticalArrangement = Arrangement.spacedBy(HpSpace.L),
        ) {
            BackPill(label = stringResource(from.label()), spoken = stringResource(from.spoken()), onClick = onBack)
            NotYet()
        }
    }
}

private fun BackTo.label(): Int = when (this) {
    BackTo.TODAY -> R.string.stats_back_today
    BackTo.TILES -> R.string.stats_back_tiles
    BackTo.STATS -> R.string.stats_back_stats
    BackTo.JOURNAL -> R.string.stats_back_journal
}

private fun BackTo.spoken(): Int = when (this) {
    BackTo.TODAY -> R.string.stats_back_to_today
    BackTo.TILES -> R.string.stats_back_to_tiles
    BackTo.STATS -> R.string.stats_back_to_stats
    BackTo.JOURNAL -> R.string.stats_back_to_journal
}

@Composable
private fun NotYet() {
    BasicText(
        text = stringResource(R.string.stats_not_yet),
        style = HpType.body().copy(color = HpTheme.colors.muted),
    )
}
