package com.habitspen.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.app.cannotopen.CannotOpenScreen
import com.habitspen.app.trial.TrialEvent
import com.habitspen.app.trial.TrialScreen
import com.habitspen.app.trial.TrialViewModel
import com.habitspen.core.data.StoreState

/**
 * Launcher activity for Habits Pen. Kept at com.habitspen.app.MainActivity (ADR 0001 rule 2).
 */
class MainActivity : ComponentActivity() {

    private val trialViewModel: TrialViewModel by lazy {
        val graph = (application as HabitsApplication).graph
        ViewModelProvider(this, TrialViewModelFactory(graph))[TrialViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        // First activity of a process starts fresh instead of restoring stale background state (02 §5.4).
        val restoredState = if (processStarted) savedInstanceState else null
        processStarted = true
        super.onCreate(restoredState)

        val graph = (application as HabitsApplication).graph
        graph.store.open()
        splashScreen.setKeepOnScreenCondition {
            graph.store.state.value is StoreState.Opening
        }

        setContent {
            val storeState by graph.store.state.collectAsStateWithLifecycle()
            when (val current = storeState) {
                is StoreState.Opening -> Unit

                is StoreState.CannotOpen -> CannotOpenScreen(
                    problem = current.problem,
                    onTryAgain = graph.store::open,
                )

                is StoreState.Ready -> TrialScreen(viewModel = trialViewModel)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        trialViewModel.onEvent(TrialEvent.RefreshToday)
    }

    private companion object {
        var processStarted: Boolean = false
    }
}

private class TrialViewModelFactory(private val graph: AppGraph) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == TrialViewModel::class.java) { "Unsupported ViewModel class: $modelClass" }
        // Reason: type equality is checked directly on the line above before returning T.
        @Suppress("UNCHECKED_CAST")
        return TrialViewModel(
            store = graph.store,
            clock = graph.clock,
            default = graph.default,
        ) as T
    }
}
