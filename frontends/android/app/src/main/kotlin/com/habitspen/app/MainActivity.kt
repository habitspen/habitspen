package com.habitspen.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.app.navigation.SheetSceneStrategy
import com.habitspen.app.notyet.SampleLoader
import com.habitspen.app.trial.TrialEvent
import com.habitspen.app.trial.TrialViewModel
import com.habitspen.feature.tiles.navigation.tilesEntries
import com.habitspen.feature.tiles.navigation.tilesViewModelFactory
import java.io.File

/** Where `adb push` leaves the sample backup (stage-b.md §7.2). */
private const val SAMPLE_FILE = "sample-backup.json"

/**
 * Launcher activity for Habits Pen. Kept at com.habitspen.app.MainActivity (ADR 0001 rule 2).
 */
class MainActivity : ComponentActivity() {

    private val appViewModel: AppViewModel by lazy {
        val graph = (application as HabitsApplication).graph
        val files = applicationContext
        val sample = SampleLoader(graph.store, graph.io) { File(files.getExternalFilesDir(null), SAMPLE_FILE) }
        ViewModelProvider(this, AppViewModelFactory(graph, sample))[AppViewModel::class.java]
    }

    private val trialViewModel: TrialViewModel by lazy {
        val graph = (application as HabitsApplication).graph
        ViewModelProvider(this, TrialViewModelFactory(graph))[TrialViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        // First activity of a process starts fresh instead of restoring stale background state (02 §5.4, C6).
        val restoredState = if (processStarted) savedInstanceState else null
        val shouldPlayColdIntro = !introPlayed
        processStarted = true
        super.onCreate(restoredState)
        enableEdgeToEdge()
        SteadyRefreshRate.apply(this)

        val graph = (application as HabitsApplication).graph
        graph.store.open()
        val appStateFlow = appViewModel.state
        splashScreen.setKeepOnScreenCondition {
            appStateFlow.value.screenMode is AppScreenMode.Opening
        }
        splashScreen.setOnExitAnimationListener { splashView ->
            // Remove Android's default splash fade so HpLaunchIntro takes over seamlessly (SH-01).
            splashView.remove()
        }

        val features = Features(tiles = tilesViewModelFactory(graph.store, graph.clock)) { scope, onDone, onHistory ->
            scope.tilesEntries(
                store = graph.store,
                clock = graph.clock,
                sheet = SheetSceneStrategy.sheetMetadata(),
                onDone = onDone,
                onHistory = { onHistory() },
            )
        }

        setContent {
            val appState by appStateFlow.collectAsStateWithLifecycle()
            LaunchedEffect(appState.theme) {
                val barStyle = if (appState.theme.isDark) {
                    SystemBarStyle.dark(TRANSPARENT_SCRIM)
                } else {
                    SystemBarStyle.light(TRANSPARENT_SCRIM, TRANSPARENT_SCRIM)
                }
                enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
                // With three buttons Android keeps them on a veil, as behind today's app.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) window.isNavigationBarContrastEnforced = true
            }
            AppRoot(
                state = appState,
                playColdIntro = shouldPlayColdIntro,
                onColdIntroFinished = { introPlayed = true },
                onEvent = appViewModel::onEvent,
                trialViewModel = trialViewModel,
                features = features,
            )
        }
    }

    override fun onResume() {
        super.onResume()
        SteadyRefreshRate.apply(this)
        trialViewModel.onEvent(TrialEvent.RefreshToday)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) SteadyRefreshRate.apply(this)
    }

    private companion object {
        const val TRANSPARENT_SCRIM: Int = 0
        var processStarted: Boolean = false
        var introPlayed: Boolean = false
    }
}

private class AppViewModelFactory(private val graph: AppGraph, private val sample: SampleLoader) :
    ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == AppViewModel::class.java) { "Unsupported ViewModel class: $modelClass" }
        // Reason: type equality is checked directly on the line above before returning T.
        @Suppress("UNCHECKED_CAST")
        return AppViewModel(store = graph.store, sample = sample) as T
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
