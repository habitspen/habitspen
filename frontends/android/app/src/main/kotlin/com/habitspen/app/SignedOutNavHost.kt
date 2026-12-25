package com.habitspen.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.habitspen.app.navigation.PageStack
import com.habitspen.app.navigation.WelcomeKey
import com.habitspen.app.navigation.appNavSavedStateConfig
import com.habitspen.app.navigation.pageBack
import com.habitspen.app.navigation.pageForward
import com.habitspen.core.designsystem.theme.HpTheme
import com.habitspen.feature.auth.navigation.AuthLinks
import com.habitspen.feature.auth.navigation.LogInKey
import com.habitspen.feature.auth.navigation.Welcome

/**
 * What a phone with nobody signed in and no guest shows: Welcome with logging in over it, or, once
 * the phone has been past Welcome, logging in alone.
 */
@Composable
internal fun SignedOutNavHost(welcomeSeen: Boolean, onEvent: (AppEvent) -> Unit, features: Features) {
    // Its own shelf for state holders: nothing typed before one sign-out is there after the next.
    val owner = rememberViewModelStoreOwner()
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
        val first = if (welcomeSeen) LogInKey(isFirst = true) else WelcomeKey
        val backStack = rememberNavBackStack(configuration = appNavSavedStateConfig, first)
        val pages = remember(backStack) { PageStack(backStack) }
        val motion = HpTheme.motion
        val isGlass = HpTheme.colors.isGlass
        val links = AuthLinks(
            onBack = pages::close,
            onMoment = { onEvent(AppEvent.Account(it)) },
            onToast = { onEvent(AppEvent.Say(it)) },
            open = pages::open,
            onBackToLogIn = { pages.closeDownTo { it is LogInKey } },
        )
        NavDisplay(
            backStack = backStack,
            onBack = pages::close,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            transitionSpec = { pageForward(motion, isGlass) },
            popTransitionSpec = { pageBack(motion, isGlass) },
            predictivePopTransitionSpec = { pageBack(motion, isGlass) },
            entryProvider = entryProvider {
                entry<WelcomeKey> {
                    Welcome(factory = features.account.welcome, onLogIn = { pages.open(WelcomeKey, LogInKey()) })
                }
                features.account.pages.addTo(this, links)
            },
        )
    }
}
