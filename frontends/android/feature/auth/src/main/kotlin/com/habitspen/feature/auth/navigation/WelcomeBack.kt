package com.habitspen.feature.auth.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.habitspen.core.data.HabitStore
import com.habitspen.feature.auth.welcomeback.WelcomeBackScreen
import com.habitspen.feature.auth.welcomeback.WelcomeBackViewModel

/** Makes the greeting's state holder. */
public fun welcomeBackViewModelFactory(store: HabitStore): ViewModelProvider.Factory = viewModelFactory {
    initializer { WelcomeBackViewModel(store) }
}

/**
 * The greeting after logging in, over everything until it is over or tapped. With [isMoving] a
 * guest's data is still on its way into the account, and it says so.
 */
@Composable
public fun WelcomeBack(factory: ViewModelProvider.Factory, isMoving: Boolean, onDone: () -> Unit) {
    val model: WelcomeBackViewModel = viewModel(factory = factory)
    val state by model.state.collectAsStateWithLifecycle()
    BackHandler(onBack = onDone)
    WelcomeBackScreen(state = state, isMoving = isMoving, onDone = onDone)
}
