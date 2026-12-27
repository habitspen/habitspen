package com.habitspen.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.savedstate.serialization.SavedStateConfiguration
import com.habitspen.core.designsystem.controls.HpSheet
import com.habitspen.core.ui.LocalSheetGuard
import com.habitspen.core.ui.SheetGuard
import com.habitspen.core.ui.TALL_SHEET_METADATA
import com.habitspen.feature.auth.navigation.ForgotPasswordKey
import com.habitspen.feature.auth.navigation.LogInKey
import com.habitspen.feature.auth.navigation.ResetCodeKey
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.settings.navigation.LicenceKey
import com.habitspen.feature.settings.navigation.LicencesKey
import com.habitspen.feature.settings.navigation.SettingsPageKey
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import kotlinx.serialization.serializer

/**
 * The single root Navigation 3 key for Habits Pen's five-tab home shell (ADR 0005, stage-b.md §7).
 */
@Serializable
public data object HomeKey : NavKey

/** The first screen of a fresh install, under the page that logs in (stage-e.md §3.3). */
@Serializable
public data object WelcomeKey : NavKey

/**
 * Explicit [SerializersModule] registering every [NavKey] subclass without runtime reflection
 * (ADR 0005, F22).
 */
public val appNavSerializersModule: SerializersModule = SerializersModule {
    polymorphic(NavKey::class) {
        subclass(HomeKey::class, serializer<HomeKey>())
        subclass(WelcomeKey::class, serializer<WelcomeKey>())
        subclass(LogInKey::class, serializer<LogInKey>())
        subclass(ForgotPasswordKey::class, serializer<ForgotPasswordKey>())
        subclass(ResetCodeKey::class, serializer<ResetCodeKey>())
        subclass(HabitEditorKey::class, serializer<HabitEditorKey>())
        subclass(RoutineEditorKey::class, serializer<RoutineEditorKey>())
        subclass(HabitPageKey::class, serializer<HabitPageKey>())
        subclass(JournalWriterKey::class, serializer<JournalWriterKey>())
        subclass(SettingsPageKey::class, serializer<SettingsPageKey>())
        subclass(LicencesKey::class, serializer<LicencesKey>())
        subclass(LicenceKey::class, serializer<LicenceKey>())
    }
}

/**
 * Saved-state configuration passed to `rememberNavBackStack` for [NavKey] persistence across
 * configuration changes.
 */
public val appNavSavedStateConfig: SavedStateConfiguration = SavedStateConfiguration {
    serializersModule = appNavSerializersModule
}

/**
 * Navigation 3 [SceneStrategy] that renders entries marked with [sheetMetadata] inside [HpSheet]
 * as an [OverlayScene] over the underlying screen (ADR 0005 rule 4, stage-b.md §5.1).
 */
public class SheetSceneStrategy<T : Any> : SceneStrategy<T> {

    /** Navigation 3 makes a new scene whenever the back stack changes; a sheet's state outlives them. */
    private val sheets = mutableMapOf<Any, SheetSceneState>()

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val lastEntry = entries.lastOrNull() ?: return null
        val isSheet = lastEntry.metadata[SHEET_KEY] as? Boolean ?: false
        if (!isSheet) return null
        val previous = entries.dropLast(1)
        val state = sheets[lastEntry.contentKey]?.takeIf { it.isOpen }
            ?: SheetSceneState().also { sheets[lastEntry.contentKey] = it }
        return SheetOverlayScene(
            entry = lastEntry,
            state = state,
            previousEntries = previous,
            onBack = onBack,
        )
    }

    /** Metadata builders for sheet-presented Navigation 3 entries. */
    public companion object {
        private const val SHEET_KEY = "habitspen.sheet"

        /** Marks a Navigation 3 `entry(...)` to render as an [HpSheet] overlay. */
        public fun sheetMetadata(): Map<String, Any> = mapOf(SHEET_KEY to true)
    }
}

private class SheetSceneState {
    val closed = CompletableDeferred<Unit>()

    /** Set by the screen inside, read by the sheet. */
    val guard = SheetGuard()
    var isOpen: Boolean by mutableStateOf(true)
}

private data class SheetOverlayScene<T : Any>(
    private val entry: NavEntry<T>,
    private val state: SheetSceneState,
    override val previousEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {
    override val key: Any = entry.contentKey
    override val entries: List<NavEntry<T>> = listOf(entry)
    override val overlaidEntries: List<NavEntry<T>> = previousEntries
    override val content: @Composable () -> Unit = {
        HpSheet(
            visible = state.isOpen,
            onDismiss = onBack,
            canClose = state.guard.canClose,
            onCloseBlocked = { state.guard.onCloseBlocked() },
            onClosed = { state.closed.complete(Unit) },
            showHandle = entry.metadata[TALL_SHEET_METADATA] != true,
            // Every screen that is a sheet of its own is an editor: a habit, a Routine, the writer.
            isEditor = true,
        ) {
            CompositionLocalProvider(LocalSheetGuard provides state.guard) {
                entry.Content()
            }
        }
    }

    /** The entry has left the back stack: Navigation 3 keeps the sheet until it has slid out. */
    override suspend fun onRemove() {
        state.isOpen = false
        state.closed.await()
    }
}
