package com.habitspen.buildlogic

/**
 * Banned Maven coordinates enforcing docs/plans/kotlin-android-rebuild/02-system-architecture.md §6.
 */
object BannedDependencies {

    private const val TEST_RUNNER = "unified-test-platform"

    private val BANNED_GROUPS: Map<String, String> = mapOf(
        "com.google.android.gms" to "no Play services (02 §6)",
        "com.google.firebase" to "no Firebase / Play services (02 §6)",
        "com.google.android.play" to "no Play libraries (02 §6)",
        "com.google.android.material" to "custom design system, no Material (02 §6)",
        "androidx.compose.material3" to "custom design system, no Material 3 (02 §6)",
        "com.google.dagger" to "hand-written DI graphs only (ADR 0004, 02 §6)",
        "io.insert-koin" to "hand-written DI graphs only (ADR 0004, 02 §6)",
        "dev.zacsweers.metro" to "hand-written DI graphs only (ADR 0004, 02 §6)",
        "com.squareup.retrofit2" to "OkHttp + kotlinx.serialization only (ADR 0003, 02 §6)",
        "io.ktor" to "OkHttp + kotlinx.serialization only (ADR 0003, 02 §6)",
        "com.google.code.gson" to "kotlinx.serialization only (ADR 0003, 02 §6)",
        "com.squareup.moshi" to "kotlinx.serialization only (ADR 0003, 02 §6)",
        "androidx.room3" to "direct SQLite via androidx.sqlite only (ADR 0007, 02 §6)",
        "app.cash.sqldelight" to "direct SQLite via androidx.sqlite only (ADR 0007, 02 §6)",
        "io.requery" to "direct SQLite via androidx.sqlite only (ADR 0007, 02 §6)",
        "androidx.room" to "direct SQLite via androidx.sqlite only (ADR 0007, 02 §6)",
        "androidx.work" to "not used in first version (02 §6)",
        "io.mockk" to "fakes only, no mocking libraries (02b F18, 02 §6)",
        "org.mockito" to "fakes only, no mocking libraries (02b F18, 02 §6)",
        "com.jakewharton.timber" to "use Android Log with constant messages (02 §6)",
        "com.google.accompanist" to "deprecated / unnecessary (02 §6)",
        "io.sentry" to "no third-party crash reporting SDK (02 §6)",
    )

    private val BANNED_GROUP_PREFIXES: Map<String, String> = mapOf(
        "io.reactivex" to "use Kotlin coroutines and Flow (02 §6)",
    )

    /**
     * Checks whether [group]:[module] is banned in [configurationName].
     * Returns null if allowed, or an explanation if banned.
     */
    fun violationOrNull(
        group: String,
        module: String,
        configurationName: String,
        projectPath: String = "",
    ): String? {
        // `androidx.benchmark` brings Moshi, and `:benchmark` is never part of the app (02b X6).
        if (projectPath == ":benchmark" && group == "com.squareup.moshi") return null
        // Android's test runner on the PC, which drives the phone for `:benchmark`, is built with Dagger.
        if (projectPath == ":benchmark" && configurationName.startsWith(TEST_RUNNER)) return null

        if (group == "org.jetbrains.kotlin" && module == "kotlin-reflect") {
            return if (configurationName.contains("test", ignoreCase = true)) {
                null
            } else {
                "Banned dependency $group:$module in `$configurationName`: no reflection at run time (02 §6)"
            }
        }

        if (group == "androidx.compose.material" && module.startsWith("material")) {
            return "Banned dependency $group:$module in `$configurationName`: custom design system, no Material (02 §6)"
        }

        if (group == "androidx.navigation" && module == "navigation-compose") {
            return "Banned dependency $group:$module in `$configurationName`: Navigation 3 only (ADR 0005, 02 §6)"
        }

        if (group == "androidx.security" && module == "security-crypto") {
            return "Banned dependency $group:$module in `$configurationName`: deprecated (02 §6)"
        }

        BANNED_GROUPS[group]?.let { reason ->
            return "Banned dependency $group:$module in `$configurationName`: $reason"
        }

        for ((prefix, reason) in BANNED_GROUP_PREFIXES) {
            if (group == prefix || group.startsWith("$prefix.")) {
                return "Banned dependency $group:$module in `$configurationName`: $reason"
            }
        }

        return null
    }
}
