package com.habitspen.app

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.SyncStatus
import com.habitspen.core.data.WriteResult
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.security.AppLock
import com.habitspen.core.security.LockState
import com.habitspen.core.ui.ToastWords
import com.habitspen.core.ui.download.SyncNews
import com.habitspen.feature.auth.navigation.AccountMoment
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.TilesMessage
import com.habitspen.feature.today.navigation.TodayMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Which top-level screen [MainActivity] renders (stage-b.md §7).
 */
@Immutable
public sealed interface AppScreenMode {
    /** Database is still opening while the splash screen remains visible. */
    public data object Opening : AppScreenMode

    /** Opening `habits.db` failed; show the calm cannot-open screen. */
    public data class CannotOpen(
        /** Classified open failure. */
        val problem: OpenProblem,
    ) : AppScreenMode

    /**
     * Nobody is signed in and the phone is no guest's: Welcome, or logging in once the phone has been
     * past it ([AppUiState.welcomeSeen]).
     */
    public data object Welcome : AppScreenMode

    /** Store is open and ready; show the five-tab Home shell. */
    public data object Home : AppScreenMode
}

/**
 * One-shot toast signal queued for `:app`'s root `HpToastHost` (stage-b.md §5.2).
 */
@Immutable
public data class AppToastRequest(
    /** Monotonic identifier so identical messages still re-trigger the host. */
    val id: Long,
    /** Message key rendered from `strings.xml`. */
    val kind: AppToastKind,
)

/** Standard app-level toast kinds. */
@Immutable
public sealed interface AppToastKind {
    /** Something Today did or couldn't do. */
    public data class Today(
        /** What. */
        val message: TodayMessage,
    ) : AppToastKind

    /** Words a screen wrote itself, with its own Undo if it has one. */
    public data class Words(
        /** What. */
        val words: ToastWords,
    ) : AppToastKind

    /** Something the Tiles tab did or couldn't do. */
    public data class Tiles(
        /** What. */
        val message: TilesMessage,
    ) : AppToastKind

    /** What an editor did. */
    public data class Editor(
        /** How the editor was left. */
        val outcome: EditorOutcome,
    ) : AppToastKind

    /** Undo was refused by a rule or a limit. */
    public data class Refused(
        /** Why. */
        val problem: WriteProblem,
    ) : AppToastKind

    /** Undo could not be written. */
    public data class Failed(
        /** True when the phone is out of space. */
        val storageFull: Boolean,
    ) : AppToastKind
}

/**
 * Immutable root UI state owned by [AppViewModel] (ADR 0005, S2).
 */
@Immutable
public data class AppUiState(
    /** Active top-level screen mode. */
    val screenMode: AppScreenMode = AppScreenMode.Opening,
    /** Active visual theme from `meta.theme`. */
    val theme: ThemeId = ThemeId.LIGHT,
    /** Active per-device accent from `meta.hp_accent`. */
    val accent: AccentId = AccentId.ORANGE,
    /** Whether perfect-day celebrations play. */
    val celebrations: Boolean = true,
    /** Whether in-app reduced motion is enabled. */
    val reduceMotion: Boolean = false,
    /** Whether haptic ticks are enabled. */
    val haptics: Boolean = true,
    /** Pending one-shot toast request, if any. */
    val toast: AppToastRequest? = null,
    /** The lock: whether its page covers the app, and how the last question went. */
    val lock: LockState = LockState(),
    /** A tapped notification that hasn't been followed yet. */
    val link: AppLink.Reminder? = null,
    /** The habit whose page [link] opens: it is one, and it is still there, archived ones too. */
    val linkHabit: String? = null,
    /** The phone has been past Welcome, so signed out it opens logging in. */
    val welcomeSeen: Boolean = false,
    /** The greeting over the app after a log-in: null for none, true while a guest's data moves. */
    val welcomeBack: Boolean? = null,
    /** What the tabs say about the sync. */
    val syncNews: SyncNews = SyncNews(),
    /** Grows with each log-in: Home then shows Today, with nothing over it. */
    val logIns: Int = 0,
    /** The speed this phone was found to scroll evenly at, as stored; null while it keeps up. */
    val scrollLimit: String? = null,
)

/**
 * Events handled by [AppViewModel].
 */
public sealed interface AppEvent {
    /** The app is in front: asks to unlock it, if that is due. */
    public data object Shown : AppEvent

    /** The app is off the screen, not just turning: it locks, if the lock is on. */
    public data object Hidden : AppEvent

    /** The button on the lock page. */
    public data object Unlock : AppEvent

    /** A notification was tapped. */
    public data class LinkOpened(
        /** Where it leads. */
        val link: AppLink.Reminder,
    ) : AppEvent

    /** [AppUiState.link] was followed. */
    public data object LinkFollowed : AppEvent

    /** Retries opening `habits.db` from `CannotOpenScreen`. */
    public data object TryAgain : AppEvent

    /** The account pages have something the app has to know. */
    public data class Account(
        /** What. */
        val moment: AccountMoment,
    ) : AppEvent

    /** The greeting after a log-in is over. */
    public data object WelcomeBackDone : AppEvent

    /** A screen has something to say, in its own words. */
    public data class Say(
        /** What. */
        val words: ToastWords,
    ) : AppEvent

    /** Today has something to say. */
    public data class TodaySaid(
        /** What. */
        val message: TodayMessage,
    ) : AppEvent

    /** The Tiles tab has something to say. */
    public data class TilesSaid(
        /** What. */
        val message: TilesMessage,
    ) : AppEvent

    /** An editor was left. */
    public data class EditorDone(
        /** How. */
        val outcome: EditorOutcome,
    ) : AppEvent

    /** Undo on "<name> archived". */
    public data class UndoArchive(
        /** The archived habit. */
        val habit: HabitId,
    ) : AppEvent

    /** This phone can't keep up with its screen's speed when it scrolls. */
    public data class ScrollsSlower(
        /** The speed it keeps up with, as it is stored. */
        val limit: String,
    ) : AppEvent

    /** Marks [id] as shown by the toast host. */
    public data class ConsumeToast(
        /** Consumed request ID. */
        val id: Long,
    ) : AppEvent
}

/**
 * Process-level ViewModel owning [HabitStore] observation, the look it asks for, and root
 * toast requests so `@Composable`s never touch the store directly (HP10, ADR 0005).
 */
internal class AppViewModel(private val store: HabitStore, private val lock: AppLock) : ViewModel() {

    private val mutableState = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()

    private var nextToastId: Long = 1L

    init {
        viewModelScope.launch {
            store.state.collect(::onStoreState)
        }
        viewModelScope.launch {
            lock.state.collect { showLock() }
        }
        viewModelScope.launch {
            store.sync.status.map(::syncNewsOf).distinctUntilChanged().collect { news ->
                mutableState.update { it.copy(syncNews = news) }
            }
        }
    }

    fun onEvent(event: AppEvent) {
        when (event) {
            AppEvent.Shown -> viewModelScope.launch { lock.onShown() }

            AppEvent.Hidden -> {
                lock.onHidden()
                // At once: Android may photograph the app before anything else runs.
                showLock()
            }

            AppEvent.Unlock -> viewModelScope.launch { lock.unlock() }

            is AppEvent.LinkOpened -> mutableState.update { it.withLink(event.link, store.state.value) }

            AppEvent.LinkFollowed -> mutableState.update { it.copy(link = null, linkHabit = null) }

            AppEvent.TryAgain -> store.open()

            is AppEvent.Account -> onAccount(event.moment)

            AppEvent.WelcomeBackDone -> mutableState.update { it.copy(welcomeBack = null) }

            is AppEvent.Say -> queueToast(AppToastKind.Words(event.words))

            is AppEvent.TodaySaid -> queueToast(AppToastKind.Today(event.message))

            is AppEvent.TilesSaid -> queueToast(AppToastKind.Tiles(event.message))

            is AppEvent.EditorDone -> if (event.outcome != EditorOutcome.Closed) {
                queueToast(AppToastKind.Editor(event.outcome))
            }

            is AppEvent.UndoArchive -> restore(event.habit)

            // Not kept when the phone is full: it then finds out again after the next start.
            is AppEvent.ScrollsSlower -> viewModelScope.launch {
                store.settings.set(DeviceSetting.ScrollLimit(event.limit))
            }

            is AppEvent.ConsumeToast -> mutableState.update { current ->
                if (current.toast?.id == event.id) current.copy(toast = null) else current
            }
        }
    }

    private fun onAccount(moment: AccountMoment) {
        when (moment) {
            AccountMoment.LoggingIn -> lock.onLogInStarted()

            is AccountMoment.LoggedIn -> mutableState.update {
                it.copy(welcomeBack = moment.moving, logIns = it.logIns + 1)
            }
        }
    }

    // From the data as it is now: a value worked out a moment ago must not open a locked app.
    private fun showLock() {
        mutableState.update { it.copy(lock = lock.stateFor(store.state.value)) }
    }

    /** Keeps [link] until it is followed. On Welcome there is nowhere to go, so it is dropped. */
    private fun AppUiState.withLink(link: AppLink.Reminder?, stored: StoreState): AppUiState {
        val snapshot = (stored as? StoreState.Ready)?.snapshot
        val kept = link.takeIf { snapshot?.meta?.mode != Mode.SIGNED_OUT }
        val habit = (kept as? AppLink.Reminder.OfHabit)?.id
        return copy(
            link = kept,
            linkHabit = habit?.takeIf { id -> snapshot?.habits.orEmpty().any { it.id.value == id } },
        )
    }

    private fun onStoreState(storeState: StoreState) {
        when (storeState) {
            StoreState.Opening -> mutableState.update { it.copy(screenMode = AppScreenMode.Opening) }

            is StoreState.CannotOpen -> mutableState.update {
                it.copy(screenMode = AppScreenMode.CannotOpen(storeState.problem))
            }

            is StoreState.Ready -> {
                val snap = storeState.snapshot
                val appearance = snap.meta.appearance
                val isFresh = snap.meta.mode == Mode.SIGNED_OUT
                mutableState.update { current ->
                    current.copy(
                        screenMode = if (isFresh) AppScreenMode.Welcome else AppScreenMode.Home,
                        welcomeSeen = snap.meta.welcomeSeen,
                        theme = appearance.theme,
                        accent = appearance.accent,
                        celebrations = appearance.celebrations,
                        reduceMotion = appearance.reduceMotion,
                        haptics = appearance.haptics,
                        scrollLimit = snap.meta.scrollLimit,
                        // In the same step as the screen, so that Home is never drawn before the lock.
                        lock = lock.stateFor(storeState),
                    ).withLink(current.link, storeState)
                }
            }
        }
    }

    private fun restore(habit: HabitId) {
        viewModelScope.launch {
            when (val result = store.habits.restore(habit)) {
                is WriteResult.Refused -> queueToast(AppToastKind.Refused(result.problem))

                is WriteResult.Failed -> queueToast(
                    AppToastKind.Failed(storageFull = result.problem == OpenProblem.StorageFull),
                )

                is WriteResult.Saved, WriteResult.Gone -> Unit
            }
        }
    }

    private fun queueToast(kind: AppToastKind) {
        val request = AppToastRequest(id = nextToastId++, kind = kind)
        mutableState.update { it.copy(toast = request) }
    }
}

private fun syncNewsOf(status: SyncStatus): SyncNews = SyncNews(
    arrivingRows = status.downloadedRows.takeIf { status.firstDownload },
    updateRequired = status.updateRequired,
)
