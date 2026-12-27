package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BannedDependenciesTest {

    @Test
    fun `banned coordinates fail`() {
        val banned = listOf(
            "com.google.android.gms" to "play-services-base",
            "com.google.firebase" to "firebase-analytics",
            "com.google.android.play" to "review",
            "com.google.android.material" to "material",
            "androidx.compose.material" to "material",
            "androidx.compose.material3" to "material3",
            "com.google.dagger" to "hilt-android",
            "io.insert-koin" to "koin-core",
            "dev.zacsweers.metro" to "runtime",
            "com.squareup.retrofit2" to "retrofit",
            "io.ktor" to "ktor-client-core",
            "com.google.code.gson" to "gson",
            "com.squareup.moshi" to "moshi",
            "androidx.room3" to "room-runtime",
            "app.cash.sqldelight" to "runtime",
            "io.requery" to "sqlite-android",
            "androidx.room" to "room-runtime",
            "androidx.work" to "work-runtime",
            "androidx.navigation" to "navigation-compose",
            "io.mockk" to "mockk",
            "org.mockito" to "mockito-core",
            "androidx.security" to "security-crypto",
            "io.reactivex.rxjava3" to "rxjava",
            "com.jakewharton.timber" to "timber",
            "com.google.accompanist" to "accompanist-systemuicontroller",
            "io.sentry" to "sentry-android",
        )
        for ((group, module) in banned) {
            val error = BannedDependencies.violationOrNull(group, module, "implementation")
            assertNotNull(error, "Expected $group:$module to be banned")
            assertTrue(error.contains(group), "Expected error to mention $group: $error")
        }
    }

    @Test
    fun `mockk is banned in test configurations too`() {
        val error = BannedDependencies.violationOrNull("io.mockk", "mockk", "testImplementation")
        assertNotNull(error)
        assertTrue(error.contains("02b F18"))
    }

    @Test
    fun `kotlin-reflect is banned in runtime but allowed in tests`() {
        assertNotNull(
            BannedDependencies.violationOrNull("org.jetbrains.kotlin", "kotlin-reflect", "implementation"),
        )
        assertNull(
            BannedDependencies.violationOrNull("org.jetbrains.kotlin", "kotlin-reflect", "testRuntimeClasspath"),
        )
    }

    @Test
    fun `Moshi is allowed only in the module that is never packed`() {
        assertNull(BannedDependencies.violationOrNull("com.squareup.moshi", "moshi", "implementation", ":benchmark"))
        assertNotNull(BannedDependencies.violationOrNull("com.squareup.moshi", "moshi", "implementation", ":app"))
        assertNotNull(BannedDependencies.violationOrNull("com.google.code.gson", "gson", "implementation", ":benchmark"))
    }

    @Test
    fun `the test runner on the PC may bring what it needs, only where nothing is packed`() {
        val runner = "unified-test-platform-android-test-plugin-host-additional-test-output"
        assertNull(BannedDependencies.violationOrNull("com.google.dagger", "dagger", runner, ":benchmark"))
        assertNotNull(BannedDependencies.violationOrNull("com.google.dagger", "dagger", runner, ":app"))
        assertNotNull(BannedDependencies.violationOrNull("com.google.dagger", "dagger", "implementation", ":benchmark"))
    }

    @Test
    fun `approved libraries pass`() {
        assertNull(BannedDependencies.violationOrNull("androidx.compose.foundation", "foundation", "implementation"))
        assertNull(BannedDependencies.violationOrNull("androidx.sqlite", "sqlite-bundled", "implementation"))
        assertNull(BannedDependencies.violationOrNull("org.jetbrains.kotlinx", "kotlinx-coroutines-core", "implementation"))
    }
}
