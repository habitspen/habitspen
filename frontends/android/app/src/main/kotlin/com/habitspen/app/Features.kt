package com.habitspen.app

import androidx.lifecycle.ViewModelProvider
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.app.navigation.SheetSceneStrategy
import com.habitspen.core.data.HabitStore
import com.habitspen.core.model.HabitId
import com.habitspen.core.security.AppLock
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.auth.navigation.AuthLinks
import com.habitspen.feature.auth.navigation.authEntries
import com.habitspen.feature.auth.navigation.welcomeBackViewModelFactory
import com.habitspen.feature.auth.navigation.welcomeViewModelFactory
import com.habitspen.feature.journal.navigation.journalEntries
import com.habitspen.feature.journal.navigation.journalViewModelFactory
import com.habitspen.feature.settings.navigation.SettingsLinks
import com.habitspen.feature.settings.navigation.settingsEntries
import com.habitspen.feature.settings.navigation.settingsViewModelFactory
import com.habitspen.feature.stats.navigation.HabitPageLinks
import com.habitspen.feature.stats.navigation.habitPageEntries
import com.habitspen.feature.stats.navigation.statsViewModelFactory
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.Ringing
import com.habitspen.feature.tiles.navigation.tilesEntries
import com.habitspen.feature.tiles.navigation.tilesViewModelFactory
import com.habitspen.feature.today.navigation.todayViewModelFactory
import java.time.Clock

/** What the features' entries on the back stack call back into. */
internal class EntryLinks(
    val onEditorDone: (EditorOutcome) -> Unit,
    val onHistory: (HabitId) -> Unit,
    val habitPage: HabitPageLinks,
    val settings: SettingsLinks,
    val onToast: (ToastWords) -> Unit,
    /** Closes the page or sheet on top. */
    val onClose: () -> Unit,
)

/** Adds the features' entries to the back stack. */
internal fun interface FeatureEntries {
    fun addTo(scope: EntryProviderScope<NavKey>, links: EntryLinks)
}

/** Adds the account pages to a back stack, over Home or with nobody signed in. */
internal fun interface AccountPages {
    fun addTo(scope: EntryProviderScope<NavKey>, links: AuthLinks)
}

/** What the account screens offer: Welcome, the pages over it or over Home, and **Welcome back**. */
internal class AccountFeatures(
    val welcome: ViewModelProvider.Factory,
    val welcomeBack: ViewModelProvider.Factory,
    val pages: AccountPages,
)

/**
 * What the features offer the app. It is made outside composition, where the store may be handed on
 * (HP10): [account], [today], [tiles], [journal], [stats] and [settings] make the state holders of
 * those screens, and [entries] adds the editors, the writer and the Habit page.
 */
internal class Features(
    val account: AccountFeatures,
    val today: ViewModelProvider.Factory,
    val tiles: ViewModelProvider.Factory,
    val journal: ViewModelProvider.Factory,
    val stats: ViewModelProvider.Factory,
    val settings: ViewModelProvider.Factory,
    val entries: FeatureEntries,
)

/** The features over [store] with [ringing] and [lock], for the app and for its tests. */
internal fun featuresOf(
    store: HabitStore,
    clock: Clock,
    ringing: Ringing,
    lock: AppLock,
    onSecretShown: (Boolean) -> Unit = {},
): Features = Features(
    account = AccountFeatures(
        welcome = welcomeViewModelFactory(store, clock),
        welcomeBack = welcomeBackViewModelFactory(store),
        pages = { scope, links -> scope.authEntries(store = store, clock = clock, links = links) },
    ),
    today = todayViewModelFactory(store, clock),
    tiles = tilesViewModelFactory(store, clock),
    journal = journalViewModelFactory(store, clock),
    stats = statsViewModelFactory(store, clock),
    settings = settingsViewModelFactory(store, lock),
) { scope, links ->
    val sheet = SheetSceneStrategy.sheetMetadata()
    scope.tilesEntries(
        store = store,
        clock = clock,
        ringing = ringing,
        sheet = sheet,
        onDone = links.onEditorDone,
        onHistory = links.onHistory,
    )
    scope.journalEntries(
        store = store,
        clock = clock,
        sheet = sheet,
        onToast = links.onToast,
        onDone = links.onClose,
    )
    scope.habitPageEntries(store = store, clock = clock, links = links.habitPage, onBack = links.onClose)
    scope.settingsEntries(
        store = store,
        clock = clock,
        reminders = ringing.reminders,
        lock = lock,
        links = links.settings.copy(onSecretShown = onSecretShown),
        onBack = links.onClose,
    )
}
