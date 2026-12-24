package com.habitspen.app

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.habitspen.app.notyet.SampleLoader
import com.habitspen.core.data.DeviceSetting
import com.habitspen.core.data.HabitStore
import com.habitspen.core.data.Mode
import com.habitspen.core.data.StoreState
import com.habitspen.core.data.WriteResult
import com.habitspen.core.database.OpenProblem
import com.habitspen.core.domain.limits.WriteProblem
import com.habitspen.core.model.AccentId
import com.habitspen.core.model.HabitId
import com.habitspen.core.model.ThemeId
import com.habitspen.core.ui.ToastWords
import com.habitspen.feature.tiles.navigation.EditorOutcome
import com.habitspen.feature.tiles.navigation.TilesMessage
import com.habitspen.feature.today.navigation.TodayMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
     * Nobody uses the phone yet: Welcome. From Stage E a phone that has been past it, with
     * `welcome_seen`, opens logging in instead.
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
    /** Placeholder notice for screens arriving in a later stage. */
    public data object NotYet : AppToastKind

    /** **Load sample data** found no file on the phone. */
    public data object NoSample : AppToastKind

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
    /** True when the store already holds at least one habit (hides Load sample data, §7.2). */
    val hasHabits: Boolean = false,
    /** Pending one-shot toast request, if any. */
    val toast: AppToastRequest? = null,
)

/**
 * Events handled by [AppViewModel].
 */
public sealed interface AppEvent {
    /** Retries opening `habits.db` from `CannotOpenScreen`. */
    public data object TryAgain : AppEvent

    /** Persists a new theme in `meta.theme`. */
    public data class SetTheme(
        /** Selected theme. */
        val theme: ThemeId,
    ) : AppEvent

    /** Persists a new per-device accent in `meta.hp_accent`. */
    public data class SetAccent(
        /** Selected accent. */
        val accent: AccentId,
    ) : AppEvent

    /** Persists the celebrations toggle. */
    public data class SetCelebrations(
        /** True to enable celebrations. */
        val enabled: Boolean,
    ) : AppEvent

    /** Persists the Reduce motion toggle. */
    public data class SetReduceMotion(
        /** True to enable reduced motion. */
        val enabled: Boolean,
    ) : AppEvent

    /** Persists the Vibrate on ticks toggle. */
    public data class SetHaptics(
        /** True to enable haptic ticks. */
        val enabled: Boolean,
    ) : AppEvent

    /** Shows the "Comes in a later stage of the new app." toast. */
    public data object ShowNotYetToast : AppEvent

    /** **Load sample data** on the testing card. */
    public data object LoadSample : AppEvent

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

    /** Marks [id] as shown by the toast host. */
    public data class ConsumeToast(
        /** Consumed request ID. */
        val id: Long,
    ) : AppEvent
}

/**
 * Process-level ViewModel owning [HabitStore] observation, per-device setting writes, and root
 * toast requests so `@Composable`s never touch the store directly (HP10, ADR 0005).
 */
internal class AppViewModel(private val store: HabitStore, private val sample: SampleLoader) : ViewModel() {

    private val mutableState = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = mutableState.asStateFlow()

    private var nextToastId: Long = 1L

    init {
        viewModelScope.launch {
            store.state.collect(::onStoreState)
        }
    }

    fun onEvent(event: AppEvent) {
        when (event) {
            AppEvent.TryAgain -> store.open()

            is AppEvent.SetTheme -> writeSetting(DeviceSetting.Theme(event.theme))

            is AppEvent.SetAccent -> writeSetting(DeviceSetting.Accent(event.accent))

            is AppEvent.SetCelebrations -> writeSetting(DeviceSetting.Celebrations(event.enabled))

            is AppEvent.SetReduceMotion -> writeSetting(DeviceSetting.ReduceMotion(event.enabled))

            is AppEvent.SetHaptics -> writeSetting(DeviceSetting.Haptics(event.enabled))

            AppEvent.ShowNotYetToast -> queueToast(AppToastKind.NotYet)

            AppEvent.LoadSample -> loadSample()

            is AppEvent.Say -> queueToast(AppToastKind.Words(event.words))

            is AppEvent.TodaySaid -> queueToast(AppToastKind.Today(event.message))

            is AppEvent.TilesSaid -> queueToast(AppToastKind.Tiles(event.message))

            is AppEvent.EditorDone -> if (event.outcome != EditorOutcome.Closed) {
                queueToast(AppToastKind.Editor(event.outcome))
            }

            is AppEvent.UndoArchive -> restore(event.habit)

            is AppEvent.ConsumeToast -> mutableState.update { current ->
                if (current.toast?.id == event.id) current.copy(toast = null) else current
            }
        }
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
                        theme = appearance.theme,
                        accent = appearance.accent,
                        celebrations = appearance.celebrations,
                        reduceMotion = appearance.reduceMotion,
                        haptics = appearance.haptics,
                        hasHabits = snap.habits.isNotEmpty(),
                    )
                }
            }
        }
    }

    private fun writeSetting(setting: DeviceSetting) {
        viewModelScope.launch {
            store.settings.set(setting)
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

    private fun loadSample() {
        viewModelScope.launch {
            if (!sample.load()) queueToast(AppToastKind.NoSample)
        }
    }

    private fun queueToast(kind: AppToastKind) {
        val request = AppToastRequest(id = nextToastId++, kind = kind)
        mutableState.update { it.copy(toast = request) }
    }
}
