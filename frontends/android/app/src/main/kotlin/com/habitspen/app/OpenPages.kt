package com.habitspen.app

import androidx.navigation3.runtime.NavKey
import com.habitspen.app.navigation.HomeKey
import com.habitspen.app.navigation.PageStack
import com.habitspen.app.shell.HomeTab
import com.habitspen.feature.auth.navigation.LogInKey
import com.habitspen.feature.journal.navigation.JournalLinks
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.settings.navigation.LicenceKey
import com.habitspen.feature.settings.navigation.LicencesKey
import com.habitspen.feature.settings.navigation.NotificationsLinks
import com.habitspen.feature.settings.navigation.SettingsKey
import com.habitspen.feature.settings.navigation.SettingsLinks
import com.habitspen.feature.settings.navigation.SettingsPage
import com.habitspen.feature.settings.navigation.SettingsPageKey
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.stats.navigation.HabitPageLinks
import com.habitspen.feature.stats.navigation.StatsLinks
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import java.time.LocalDate

private val NOTIFICATIONS = SettingsPageKey(SettingsPage.NOTIFICATIONS)

/**
 * Where the Journal, Stats and a Habit page lead. [showDay] closes whatever is open and shows a day
 * on Today; [showTab] does the same for a tab.
 */
internal class OpenPages(
    private val pages: PageStack,
    private val onEvent: (AppEvent) -> Unit,
    private val showDay: (LocalDate) -> Unit,
    private val showTab: (HomeTab) -> Unit,
) {
    fun journalLinks(): JournalLinks = JournalLinks(
        onWrite = { pages.open(HomeKey, it) },
        onOpenHabit = { pages.open(HomeKey, HabitPageKey(it, BackTo.JOURNAL)) },
        onToast = { onEvent(AppEvent.Say(it)) },
    )

    fun statsLinks(): StatsLinks = StatsLinks(
        onOpenHabit = { pages.open(HomeKey, HabitPageKey(it, BackTo.STATS)) },
        onOpenDay = showDay,
        onManageHabits = { showTab(HomeTab.TILES) },
    )

    fun habitPageLinks(): HabitPageLinks = HabitPageLinks(
        onEdit = { overPage(HabitEditorKey(it, showsHistory = false)) },
        onWrite = { overPage(JournalWriterKey(habitId = it)) },
        onEditEntry = { overPage(JournalWriterKey(entryId = it)) },
        onOpenDay = showDay,
        onToast = { onEvent(AppEvent.Say(it)) },
    )

    /** Settings opens its pages one over the other: a tab, **About**, the licences, one licence. */
    fun settingsLinks(): SettingsLinks = SettingsLinks(
        onOpen = { pages.open(from = under(it), key = it) },
        onAccount = ::logIn,
        onToast = { onEvent(AppEvent.Say(it)) },
        notifications = NotificationsLinks(
            onEditHabit = { pages.open(from = NOTIFICATIONS, key = HabitEditorKey(it)) },
            onEditRoutine = { pages.open(from = NOTIFICATIONS, key = RoutineEditorKey(it)) },
            onOpenTiles = { showTab(HomeTab.TILES) },
        ),
    )

    /** Logging in opens over whatever asked for it, once however often it is tapped. */
    private fun logIn(signUp: Boolean) {
        val top = pages.top ?: return
        if (top !is LogInKey) pages.open(from = top, key = LogInKey(signUp = signUp))
    }

    private fun under(key: SettingsKey): NavKey = when (key) {
        is SettingsPageKey -> HomeKey
        LicencesKey -> SettingsPageKey(SettingsPage.ABOUT)
        is LicenceKey -> LicencesKey
    }

    /** **View history & stats** in an editor: the page takes the editor's place. */
    fun historyOf(habitId: String) {
        val editor = pages.top as? HabitEditorKey ?: return
        pages.replace(editor, HabitPageKey(habitId, BackTo.TILES))
    }

    private fun overPage(key: NavKey) {
        val page = pages.top as? HabitPageKey ?: return
        pages.open(page, key)
    }
}
