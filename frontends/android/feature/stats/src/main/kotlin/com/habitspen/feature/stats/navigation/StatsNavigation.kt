package com.habitspen.feature.stats.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.habitspen.core.model.HabitId
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.stats.R
import com.habitspen.feature.stats.StatsActions
import com.habitspen.feature.stats.StatsContent
import com.habitspen.feature.stats.StatsEvent
import com.habitspen.feature.stats.StatsViewModel
import com.habitspen.feature.stats.habit.HabitBack
import com.habitspen.feature.stats.habit.HabitPageActions
import com.habitspen.feature.stats.habit.HabitPageEvent
import com.habitspen.feature.stats.habit.HabitPageScreen
import com.habitspen.feature.stats.habit.HabitPageViewModel
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import java.time.Clock
import java.time.LocalDate

// Seven tenths of the way of a 320 ms slide that slows down at its end.
private const val PAGE_ARRIVAL_MS = 112L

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

/** Makes the state holders of Stats. */
public fun statsViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory {
    initializer { StatsViewModel(store = store, clock = clock, saved = createSavedStateHandle()) }
}

/** The Stats tab. Figures are worked out only while it [isShown]. */
@Composable
public fun StatsTab(
    factory: ViewModelProvider.Factory,
    links: StatsLinks,
    isShown: Boolean,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
) {
    val model: StatsViewModel = viewModel(factory = factory)
    LaunchedEffect(model, isShown) { model.onEvent(StatsEvent.InView(isShown)) }
    val state by model.state.collectAsStateWithLifecycle()
    StatsContent(
        state = state,
        actions = StatsActions(
            event = model::onEvent,
            openHabit = links.onOpenHabit,
            openDay = links.onOpenDay,
            manageHabits = links.onManageHabits,
        ),
        bottomInset = bottomInset,
        modifier = modifier,
    )
}

/** The feature's entries: the Habit page. [onBack] closes it. */
public fun EntryProviderScope<NavKey>.habitPageEntries(
    store: HabitStore,
    clock: Clock,
    links: HabitPageLinks,
    onBack: () -> Unit,
) {
    entry<HabitPageKey> { key ->
        val model = viewModel {
            HabitPageViewModel(
                habitId = HabitId(key.habitId),
                store = store,
                clock = clock,
                saved = createSavedStateHandle(),
            )
        }
        // The calendar and the cards are built once the page has slid most of its way in.
        LaunchedEffect(model) {
            delay(PAGE_ARRIVAL_MS)
            model.onEvent(HabitPageEvent.PageArrived)
        }
        HabitPageScreen(
            viewModel = model,
            actions = HabitPageActions(
                edit = { links.onEdit(key.habitId) },
                write = { links.onWrite(key.habitId) },
                editEntry = links.onEditEntry,
                openDay = links.onOpenDay,
                say = links.onToast,
            ),
            back = HabitBack(label = key.from.label(), spoken = key.from.spoken(), go = onBack),
        )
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
