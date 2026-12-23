package com.habitspen.app.navigation

import androidx.navigation3.runtime.NavKey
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
        val keys: List<NavKey> = listOf(HomeKey)
        for (key in keys) {
            val encoded = json.encodeToString(serializer = serializer, value = key)
            val decoded = json.decodeFromString(deserializer = serializer, string = encoded)
            assertEquals(key, decoded)
        }
    }
}
