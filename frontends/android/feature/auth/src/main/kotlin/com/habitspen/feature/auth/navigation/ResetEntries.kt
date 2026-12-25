package com.habitspen.feature.auth.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.ResetTicket
import com.habitspen.feature.auth.reset.CodeEvent
import com.habitspen.feature.auth.reset.CodePage
import com.habitspen.feature.auth.reset.ForgotEvent
import com.habitspen.feature.auth.reset.ForgotPasswordPage
import com.habitspen.feature.auth.reset.ForgotPasswordViewModel
import com.habitspen.feature.auth.reset.NewPasswordLinks
import com.habitspen.feature.auth.reset.NewPasswordPage
import com.habitspen.feature.auth.reset.NewPasswordViewModel
import com.habitspen.feature.auth.reset.ResetCodeViewModel
import java.time.Clock

/** The two pages of choosing a new password by code (AC-04). */
internal fun EntryProviderScope<NavKey>.resetEntries(store: HabitStore, clock: Clock, links: AuthLinks) {
    entry<ForgotPasswordKey> { key ->
        ForgotPasswordEntry(factory = forgotFactory(store, clock, key), key = key, links = links)
    }
    entry<ResetCodeKey> { key ->
        ResetCodeEntry(
            factory = codeFactory(store, clock, key),
            newPassword = { ticket -> newPasswordFactory(store, key, ticket) },
            key = key,
            links = links,
        )
    }
}

private fun forgotFactory(store: HabitStore, clock: Clock, key: ForgotPasswordKey): ViewModelProvider.Factory =
    viewModelFactory {
        initializer {
            ForgotPasswordViewModel(
                store = store,
                clock = clock,
                server = key.server,
                email = key.email,
                saved = createSavedStateHandle(),
            )
        }
    }

private fun codeFactory(store: HabitStore, clock: Clock, key: ResetCodeKey): ViewModelProvider.Factory =
    viewModelFactory {
        initializer { ResetCodeViewModel(store = store, clock = clock, server = key.server, email = key.email) }
    }

private fun newPasswordFactory(store: HabitStore, key: ResetCodeKey, ticket: ResetTicket): ViewModelProvider.Factory =
    viewModelFactory {
        initializer { NewPasswordViewModel(store = store, server = key.server, ticket = ticket) }
    }

@Composable
private fun ForgotPasswordEntry(factory: ViewModelProvider.Factory, key: ForgotPasswordKey, links: AuthLinks) {
    val model: ForgotPasswordViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current
    LifecycleResumeEffect(model) {
        model.onEvent(ForgotEvent.Resumed)
        onPauseOrDispose {}
    }
    LaunchedEffect(state.codeSentTo) {
        val email = state.codeSentTo ?: return@LaunchedEffect
        focus.clearFocus()
        links.open(key, ResetCodeKey(server = key.server, email = email))
        model.onEvent(ForgotEvent.Opened)
    }
    ForgotPasswordPage(state = state, onEvent = model::onEvent, onBack = links.onBack)
}

/** The page for the code; the right code puts the page for the new password in its place. */
@Composable
private fun ResetCodeEntry(
    factory: ViewModelProvider.Factory,
    newPassword: (ResetTicket) -> ViewModelProvider.Factory,
    key: ResetCodeKey,
    links: AuthLinks,
) {
    val model: ResetCodeViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.onEvent(CodeEvent.Resumed)
        onPauseOrDispose {}
    }
    val ticket = state.ticket
    if (ticket == null) {
        CodePage(state = state, email = key.email, onEvent = model::onEvent, onBack = links.onBack)
    } else {
        NewPasswordStep(factory = remember(ticket) { newPassword(ticket) }, email = key.email, links = links)
    }
}

@Composable
private fun NewPasswordStep(factory: ViewModelProvider.Factory, email: String, links: AuthLinks) {
    val model: NewPasswordViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    NewPasswordPage(
        state = state,
        email = email,
        onEvent = model::onEvent,
        links = NewPasswordLinks(onBack = links.onBack, onLogIn = links.onBackToLogIn),
    )
}
