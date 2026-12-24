package com.habitspen.app.navigation

import androidx.navigation3.runtime.NavKey
import com.habitspen.feature.journal.navigation.JournalWriterKey
import com.habitspen.feature.settings.navigation.LicenceKey
import com.habitspen.feature.settings.navigation.LicencesKey
import com.habitspen.feature.settings.navigation.SettingsPage
import com.habitspen.feature.settings.navigation.SettingsPageKey
import com.habitspen.feature.stats.navigation.BackTo
import com.habitspen.feature.stats.navigation.HabitPageKey
import com.habitspen.feature.tiles.navigation.HabitEditorKey
import com.habitspen.feature.tiles.navigation.RoutineEditorKey
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import kotlin.test.Test

/**
 * Verifies every Navigation 3 [NavKey] round-trips cleanly through [appNavSerializersModule]
 * without runtime reflection (ADR 0005, stage-b.md §9).
 */
public class NavKeysTest {

    private val json: Json = Json {
        serializersModule = appNavSerializersModule
    }

    @Test
    public fun `every NavKey round-trips through appNavSerializersModule`() {
        val serializer = PolymorphicSerializer(NavKey::class)
        val keys: List<NavKey> = listOf(
            HomeKey,
            HabitEditorKey(),
            HabitEditorKey(habitId = "h", showsHistory = false),
            RoutineEditorKey(routineId = "r"),
            HabitPageKey(habitId = "h", from = BackTo.JOURNAL),
            SettingsPageKey(SettingsPage.DATA),
            LicencesKey,
            LicenceKey(licence = "OFL"),
            JournalWriterKey(),
            JournalWriterKey(entryId = "e", day = "2026-12-24", journalId = "j", habitId = "h"),
        )
        for (key in keys) {
            val encoded = json.encodeToString(serializer = serializer, value = key)
            val decoded = json.decodeFromString(deserializer = serializer, string = encoded)
            assertEquals(key, decoded)
        }
    }
}
