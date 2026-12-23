package com.habitspen.feature.auth.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.habitspen.core.data.HabitStore
import com.habitspen.feature.auth.welcome.WelcomeEvent
import com.habitspen.feature.auth.welcome.WelcomeScreen
import com.habitspen.feature.auth.welcome.WelcomeViewModel
import java.time.Clock

/** Makes Welcome's state holder. */
public fun welcomeViewModelFactory(store: HabitStore, clock: Clock): ViewModelProvider.Factory = viewModelFactory {
    initializer { WelcomeViewModel(store = store, clock = clock) }
}

/**
 * The first screen of a fresh install. **Start without an account** makes the phone a guest's, and
 * the app then shows Home. [onLogIn] opens logging in.
 */
@Composable
public fun Welcome(factory: ViewModelProvider.Factory, onLogIn: () -> Unit, modifier: Modifier = Modifier) {
    val model: WelcomeViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.onEvent(WelcomeEvent.Shown) }
    WelcomeScreen(state = state, onEvent = model::onEvent, onLogIn = onLogIn, modifier = modifier)
}
