package com.habitspen.app

import androidx.navigation3.runtime.NavKey
import com.habitspen.app.navigation.HomeKey
import com.habitspen.app.navigation.PageStack
import com.habitspen.app.shell.HomeTab
import com.habitspen.feature.journal.navigation.JournalLinks
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.stats.navigation.HabitPageLinks
import com.habitspen.feature.stats.navigation.StatsLinks
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import java.time.LocalDate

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
