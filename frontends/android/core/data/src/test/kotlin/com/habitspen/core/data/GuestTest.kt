package com.habitspen.core.data

import com.habitspen.core.domain.limits.MAX_JOURNALS
import com.habitspen.core.domain.limits.MAX_JOURNAL_ENTRIES_PER_DAY
import com.habitspen.core.domain.limits.MAX_PROMPTS
import com.habitspen.core.model.Journal
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** A guest has everything an account has, and nothing of it leaves the phone (GU-01, SH-20). */
public class GuestTest {

    @Test
    public fun `a guest gets one main journal and the limits of everyone`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        withStore(dispatcher) { store, _ ->
            store.startGuest().saved()
            val main: Journal = store.requireSnapshot().journals.single()
            assertTrue(main.isMain)
            assertEquals("Journal", main.name)

            assertEquals(32 to 128, MAX_JOURNALS to MAX_JOURNAL_ENTRIES_PER_DAY)
            assertEquals(100, MAX_PROMPTS)

            store.startGuest().saved()
            assertEquals(listOf(main), store.requireSnapshot().journals)
        }
    }

    @Test
    public fun `only the network module can reach a network`() {
        val android = File(System.getProperty("user.dir")).resolve("../..").canonicalFile
        val sources = listOf("core", "feature", "app")
            .flatMap { android.resolve(it).walkTopDown().toList() }
            .filter { it.extension == "kt" || it.name == "AndroidManifest.xml" }
            .filter { file -> file.invariantSeparatorsPath.contains("/src/main/") }
            .filter { file -> ALLOWED.none(file.invariantSeparatorsPath::contains) }
        assertTrue(sources.size > 100, "only ${sources.size} files found under $android")
        // `android.net.Uri` only names things, such as an alarm or a sound.
        val network = Regex(
            """import (java|javax)\.net\.|import android\.net\.(?!Uri\b)""" +
                """|okhttp|retrofit|io\.ktor|permission\.INTERNET""",
        )

        val reaching = sources.filter { network.containsMatchIn(it.readText()) }.map { it.name }

        assertEquals(emptyList<String>(), reaching)
    }

    private companion object {
        /** The network module, its stand-in in tests, the permission, and the names in the list of licences. */
        val ALLOWED = listOf("/core/network/", "/core/testing/", "/app/src/main/AndroidManifest.xml", "/Licences.kt")
    }
}
