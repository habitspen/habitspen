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
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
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
import com.habitspen.feature.journal.navigation.JournalOverlay
import com.habitspen.feature.journal.navigation.JournalTab
import com.habitspen.feature.settings.navigation.SettingsKey
import com.habitspen.feature.settings.navigation.SettingsTab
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
 * What the app asked Home to show: a tab, and a day on Today. It lives above the pages, as Home is
 * not composed while one covers it.
 */
private class HomeAsks {
    var tab: TabRequest? by mutableStateOf(null)
    var day: DayRequest? by mutableStateOf(null)
}

/** Home and everything that opens over it: pages, which slide, and sheets (ADR 0005). */
@Composable
internal fun HomeNavHost(onEvent: (AppEvent) -> Unit, features: Features, onBarShown: (Boolean) -> Unit) {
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
    // Sheets leave Home, and so its bar, in place; a page covers both.
    val isUnderPage = backStack.any { it is HabitPageKey || it is SettingsKey }
    LaunchedEffect(isUnderPage) { onBarShown(!isUnderPage) }

    val motion = HpTheme.motion
    val isGlass = HpTheme.colors.isGlass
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
    NavDisplay(
        backStack = backStack,
        onBack = pages::close,
        sceneStrategies = listOf(sheetStrategy),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        transitionSpec = { pageForward(motion, isGlass) },
        popTransitionSpec = { pageBack(motion, isGlass) },
        predictivePopTransitionSpec = { pageBack(motion, isGlass) },
        entryProvider = entryProvider {
            entry<HomeKey> {
                HomeTabs(onEvent = onEvent, features = features, pages = pages, open = open, asks = asks)
            }
            features.entries.addTo(this, entryLinks)
        },
    )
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
    var returns by remember { mutableIntStateOf(0) }
    val fromHome = { key: NavKey -> pages.open(HomeKey, key) }
    val todayLinks = todayLinks(open = fromHome, onEvent = onEvent, onMode = { onMode(HomeTab.TODAY, it) })
    val journalLinks = open.journalLinks()
    HomeShell(
        openPart = { openParts[it] },
        onReselectToday = { returns++ },
        request = asks.tab,
        overlay = {
            TilesOverlay(factory = features.tiles)
            TodayOverlay(factory = features.today, links = todayLinks, navigationInset = navigationInset())
            JournalOverlay(factory = features.journal, links = journalLinks)
        },
    ) { tab, isShown ->
        when (tab) {
            HomeTab.TODAY -> TodayTab(
                factory = features.today,
                links = todayLinks,
                returns = returns,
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
                links = open.settingsLinks(),
                bottomInset = hpBottomBarClearance(),
            )
        }
    }
}

/** The height of the system's own bar below the app. */
@Composable
private fun navigationInset(): Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
