package com.habitspen.app

import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.habitspen.app.scroll.ScrollLimit
import com.habitspen.app.scroll.ScrollRefreshRate
import com.habitspen.feature.tiles.navigation.Ringing
import java.time.LocalDate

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

    private val refreshRate by lazy {
        ScrollRefreshRate(this) { hz -> appViewModel.onEvent(AppEvent.ScrollsSlower(limitOf(hz).toText())) }
    }

    private val version: String by lazy { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        // First activity of a process starts fresh instead of restoring stale background state (02 §5.4, C6).
        val restoredState = if (processStarted) savedInstanceState else null
        val shouldPlayColdIntro = !introPlayed
        processStarted = true
        super.onCreate(restoredState)
        refreshRate.apply()

        val graph = (application as HabitsApplication).graph
        graph.authenticator.attach(this)
        // `savedInstanceState`, not the restored one: an activity made again has no new tap in it.
        linkAtStart(intent, isNewActivity = savedInstanceState == null)?.let(::openLink)
        graph.store.open()
        val appStateFlow = appViewModel.state
        val bars = SystemBars(this) { appStateFlow.value.theme.isDark }
        bars.apply()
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
            LaunchedEffect(appState.theme) { bars.apply() }
            LaunchedEffect(appState.scrollLimit) {
                refreshRate.limitHz = ScrollLimit.hzOf(appState.scrollLimit, version, today = today())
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
                modifier = Modifier.nestedScroll(refreshRate.scrolls),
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
        refreshRate.apply()
        (application as HabitsApplication).reminders.refresh()
        (application as HabitsApplication).graph.store.sync.appOpened()
    }

    override fun onPause() {
        privacy.onPause(hides = (application as HabitsApplication).graph.appLock.hidesRecents)
        super.onPause()
    }

    override fun onStop() {
        refreshRate.stop()
        // A turned phone only swaps the activity: that is not leaving the app.
        if (!isChangingConfigurations) {
            appViewModel.onEvent(AppEvent.Hidden)
            // With the lock on, no field stays focused, so no keyboard comes back over the lock page.
            if ((application as HabitsApplication).graph.appLock.hidesRecents) currentFocus?.clearFocus()
        }
        (application as HabitsApplication).graph.store.sync.appLeft()
        super.onStop()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        refreshRate.onTouch(event)
        return super.dispatchTouchEvent(event)
    }

    private fun today(): Long = LocalDate.now((application as HabitsApplication).graph.clock).toEpochDay()

    private fun limitOf(hz: Int) = ScrollLimit(hz = hz, version = version, epochDay = today())

    private fun openLink(link: AppLink.Reminder) {
        appViewModel.onEvent(AppEvent.LinkOpened(link))
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        refreshRate.apply()
        // App Lock asks now, not in onResume: coming back from the recent apps, Android still counts
        // the app as not in front there and refuses its window.
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) appViewModel.onEvent(AppEvent.Shown)
    }

    private companion object {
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
