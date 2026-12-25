package com.habitspen.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.habitspen.app.navigation.HomeKey
import com.habitspen.app.navigation.PageStack
import com.habitspen.app.navigation.SheetSceneStrategy
import com.habitspen.app.navigation.appNavSavedStateConfig
import com.habitspen.app.navigation.pageBack
import com.habitspen.app.navigation.pageForward
import com.habitspen.app.shell.HomeShell
import com.habitspen.app.shell.HomeTab
import com.habitspen.app.shell.TabRequest
import com.habitspen.app.shell.hpBottomBarClearance
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.core.ui.OnNewNumber
import com.habitspen.feature.auth.navigation.AuthKey
import com.habitspen.feature.auth.navigation.AuthLinks
import com.habitspen.feature.auth.navigation.LogInKey
import com.habitspen.feature.journal.navigation.JournalOverlay
import com.habitspen.feature.journal.navigation.JournalTab
import com.habitspen.feature.settings.navigation.SettingsKey
import com.habitspen.feature.settings.navigation.SettingsTab
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.stats.navigation.StatsTab
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.TilesOverlay
import com.habitspen.feature.tiles.navigation.TilesTab
import com.habitspen.feature.today.navigation.DayRequest
import com.habitspen.feature.today.navigation.TodayOverlay
import com.habitspen.feature.today.navigation.TodayTab
import java.time.LocalDate

/**
 * What the app asked Home to show: a tab, a day on Today, today again, and every sheet of a tab
 * closed. It lives above the pages, as Home is not composed while one covers it.
 */
private class HomeAsks {
    var tab: TabRequest? by mutableStateOf(null)
    var day: DayRequest? by mutableStateOf(null)

    /** Each new number brings Today back to today. */
    var returns: Int by mutableIntStateOf(0)

    /** Each new number closes the sheets and menus the tabs have open. */
    var closeSheets: Int by mutableIntStateOf(0)
}

/**
 * Home and everything that opens over it: pages, which slide, and sheets (ADR 0005). A [link] from
 * outside the app is followed as soon as it arrives; [linkHabit] is the habit whose page it opens.
 */
@Composable
internal fun HomeNavHost(
    onEvent: (AppEvent) -> Unit,
    features: Features,
    onBarShown: (Boolean) -> Unit,
    link: AppLink.Reminder? = null,
    linkHabit: String? = null,
    logIns: Int = 0,
) {
    val backStack = rememberNavBackStack(configuration = appNavSavedStateConfig, HomeKey)
    val sheetStrategy = remember { SheetSceneStrategy<NavKey>() }
    val pages = remember(backStack) { PageStack(backStack) }
    val asks = remember { HomeAsks() }
    // Grows with each asking, also after the activity was made again: Home remembers the last it met.
    var asked by rememberSaveable { mutableIntStateOf(0) }
    val showTab = { tab: HomeTab ->
        pages.closeAll()
        asks.tab = TabRequest(tab, ++asked)
    }
    val showDay = { day: LocalDate ->
        showTab(HomeTab.TODAY)
        asks.day = DayRequest(day, ++asked)
    }
    val latestEvent by rememberUpdatedState(onEvent)
    val open = remember(pages) { OpenPages(pages, { latestEvent(it) }, showDay, showTab) }
    OnNewNumber(logIns) {
        showTab(HomeTab.TODAY)
        asks.closeSheets = ++asked
    }
    FollowLink(link = link) {
        showTab(HomeTab.TODAY)
        asks.closeSheets = ++asked
        asks.returns = ++asked
        if (linkHabit != null) {
            // Two frames, so that Home has closed what it drew before a page covers it.
            repeat(2) { withFrameNanos {} }
            pages.open(HomeKey, HabitPageKey(linkHabit, BackTo.TODAY))
        }
        latestEvent(AppEvent.LinkFollowed)
    }
    // Sheets leave Home, and so its bar, in place; a page covers both.
    val isUnderPage = backStack.any { it is HabitPageKey || it is SettingsKey || it is AuthKey }
    LaunchedEffect(isUnderPage) { onBarShown(!isUnderPage) }

    val entryLinks = EntryLinks(
        onEditorDone = { outcome: EditorOutcome ->
            pages.closeEditor(habitDeleted = outcome is EditorOutcome.HabitDeleted)
            onEvent(AppEvent.EditorDone(outcome))
        },
        onHistory = { habit -> open.historyOf(habit.value) },
        habitPage = open.habitPageLinks(),
        settings = open.settingsLinks(),
        onToast = { onEvent(AppEvent.Say(it)) },
        onClose = pages::close,
    )
    val accountLinks = accountLinks(pages, onEvent)
    Pages(backStack = backStack, onBack = pages::close, sheets = sheetStrategy) {
        entry<HomeKey> {
            HomeTabs(onEvent = onEvent, features = features, pages = pages, open = open, asks = asks)
        }
        features.entries.addTo(this, entryLinks)
        features.account.pages.addTo(this, accountLinks)
    }
}

/** What is on the back stack: pages, which slide, and sheets over them. */
@Composable
private fun Pages(
    backStack: NavBackStack<NavKey>,
    onBack: () -> Unit,
    sheets: SheetSceneStrategy<NavKey>,
    entries: EntryProviderScope<NavKey>.() -> Unit,
) {
    val motion = HpTheme.motion
    val isGlass = HpTheme.colors.isGlass
    NavDisplay(
        backStack = backStack,
        onBack = onBack,
        sceneStrategies = listOf(sheets),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        transitionSpec = { pageForward(motion, isGlass) },
        popTransitionSpec = { pageBack(motion, isGlass) },
        predictivePopTransitionSpec = { pageBack(motion, isGlass) },
        entryProvider = entryProvider(builder = entries),
    )
}

/** Where the account pages lead from over Home. */
private fun accountLinks(pages: PageStack, onEvent: (AppEvent) -> Unit): AuthLinks = AuthLinks(
    onBack = pages::close,
    onMoment = { onEvent(AppEvent.Account(it)) },
    onToast = { onEvent(AppEvent.Say(it)) },
    open = pages::open,
    onBackToLogIn = { pages.closeDownTo { it is LogInKey } },
)

/**
 * Following a tapped notification (stage-d.md §5): [follow] runs once for each [link]. It closes
 * every page and sheet, without asking about changes, shows today, and opens a habit's page.
 */
@Composable
private fun FollowLink(link: AppLink.Reminder?, follow: suspend () -> Unit) {
    LaunchedEffect(link) { if (link != null) follow() }
}

@Composable
private fun HomeTabs(
    onEvent: (AppEvent) -> Unit,
    features: Features,
    pages: PageStack,
    open: OpenPages,
    asks: HomeAsks,
) {
    // What ends Edit layout, Group mode or Reorder, per tab that has it on.
    val openParts = remember { mutableStateMapOf<HomeTab, () -> Unit>() }
    val onMode = { tab: HomeTab, leave: (() -> Unit)? ->
        if (leave == null) openParts.remove(tab) else openParts[tab] = leave
    }
    val fromHome = { key: NavKey -> pages.open(HomeKey, key) }
    val todayLinks = todayLinks(open = fromHome, onEvent = onEvent, onMode = { onMode(HomeTab.TODAY, it) })
    val journalLinks = open.journalLinks()
    HomeShell(
        openPart = { openParts[it] },
        onReselectToday = { asks.returns++ },
        request = asks.tab,
        overlay = {
            TilesOverlay(factory = features.tiles, closeSheets = asks.closeSheets)
            TodayOverlay(
                factory = features.today,
                links = todayLinks,
                navigationInset = navigationInset(),
                closeSheets = asks.closeSheets,
            )
            JournalOverlay(factory = features.journal, links = journalLinks, closeSheets = asks.closeSheets)
        },
    ) { tab, isShown ->
        when (tab) {
            HomeTab.TODAY -> TodayTab(
                factory = features.today,
                links = todayLinks,
                returns = asks.returns,
                navigationInset = navigationInset(),
                openDay = asks.day,
            )

            HomeTab.TILES -> TilesTab(
                factory = features.tiles,
                links = tilesLinks(open = fromHome, onEvent = onEvent, onMode = { onMode(HomeTab.TILES, it) }),
                isShown = isShown,
                bottomInset = hpBottomBarClearance(),
            )

            HomeTab.JOURNAL -> JournalTab(
                factory = features.journal,
                links = journalLinks,
                isShown = isShown,
                bottomInset = hpBottomBarClearance(),
            )

            HomeTab.STATS -> StatsTab(
                factory = features.stats,
                links = open.statsLinks(),
                isShown = isShown,
                bottomInset = hpBottomBarClearance(),
            )

            HomeTab.SETTINGS -> SettingsTab(
                factory = features.settings,
                links = open.settingsLinks(),
                bottomInset = hpBottomBarClearance(),
            )
        }
    }
}

/** The height of the system's own bar below the app. */
@Composable
private fun navigationInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
