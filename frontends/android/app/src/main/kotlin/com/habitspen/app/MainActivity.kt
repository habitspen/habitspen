package com.habitspen.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.feature.tiles.navigation.Ringing

/**
 * Launcher activity for Habits Pen. Kept at com.habitspen.app.MainActivity (ADR 0001 rule 2).
 * It is a [FragmentActivity] because Android's question for App Lock needs one.
 */
class MainActivity : FragmentActivity() {

    private val appViewModel: AppViewModel by lazy {
        val graph = (application as HabitsApplication).graph
        ViewModelProvider(this, AppViewModelFactory(graph))[AppViewModel::class.java]
    }

    private val privacy = RecentsPrivacy(this)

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
        graph.authenticator.attach(this)
        // `savedInstanceState`, not the restored one: an activity made again has no new tap in it.
        linkAtStart(intent, isNewActivity = savedInstanceState == null)?.let(::openLink)
        graph.store.open()
        val appStateFlow = appViewModel.state
        splashScreen.setKeepOnScreenCondition {
            appStateFlow.value.screenMode is AppScreenMode.Opening
        }
        splashScreen.setOnExitAnimationListener { splashView ->
            // Remove Android's default splash fade so HpLaunchIntro takes over seamlessly (SH-01).
            splashView.remove()
        }

        val ringing = Ringing(graph.reminders, graph.ringPreview)
        val features = featuresOf(
            graph.store,
            graph.clock,
            ringing,
            graph.appLock,
            onSecretShown = privacy::showsSecret,
        )
        // The alarms wait for the start animation, so that it isn't disturbed.
        if (!shouldPlayColdIntro) graph.reminders.start()

        setContent {
            // Also while stopped, so that the lock is in the picture before the app is seen again.
            val appState by appStateFlow.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.CREATED)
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
                onColdIntroFinished = {
                    introPlayed = true
                    graph.reminders.start()
                },
                onEvent = appViewModel::onEvent,
                features = features,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        linkOf(intent)?.let(::openLink)
    }

    override fun onResume() {
        super.onResume()
        privacy.onResume(hides = (application as HabitsApplication).graph.appLock.hidesRecents)
        SteadyRefreshRate.apply(this)
        (application as HabitsApplication).reminders.refresh()
        (application as HabitsApplication).graph.store.sync.appOpened()
    }

    override fun onPause() {
        privacy.onPause(hides = (application as HabitsApplication).graph.appLock.hidesRecents)
        super.onPause()
    }

    override fun onStop() {
        // A turned phone only swaps the activity: that is not leaving the app.
        if (!isChangingConfigurations) {
            appViewModel.onEvent(AppEvent.Hidden)
            // With the lock on, no field stays focused, so no keyboard comes back over the lock page.
            if ((application as HabitsApplication).graph.appLock.hidesRecents) currentFocus?.clearFocus()
        }
        (application as HabitsApplication).graph.store.sync.appLeft()
        super.onStop()
    }

    private fun openLink(link: AppLink.Reminder) {
        appViewModel.onEvent(AppEvent.LinkOpened(link))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        SteadyRefreshRate.apply(this)
        // App Lock asks now, not in onResume: coming back from the recent apps, Android still counts
        // the app as not in front there and refuses its window.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) appViewModel.onEvent(AppEvent.Shown)
    }

    private companion object {
        const val TRANSPARENT_SCRIM: Int = 0
        var processStarted: Boolean = false
        var introPlayed: Boolean = false
    }
}

private class AppViewModelFactory(private val graph: AppGraph) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass == AppViewModel::class.java) { "Unsupported ViewModel class: $modelClass" }
        // Reason: type equality is checked directly on the line above before returning T.
        @Suppress("UNCHECKED_CAST")
        return AppViewModel(store = graph.store, lock = graph.appLock) as T
    }
}
