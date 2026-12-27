package com.habitspen.buildlogic

/**
 * Module dependency allowlist enforcing docs/plans/kotlin-android-rebuild/02-system-architecture.md §4.
 */
object ModuleRules {

    private val NON_TEST_CORE_MODULES: Set<String> = setOf(
        ":core:model",
        ":core:domain",
        ":core:sync-protocol",
        ":core:importer",
        ":core:network",
        ":core:database",
        ":core:data",
        ":core:security",
        ":core:reminders",
        ":core:designsystem",
        ":core:ui",
    )

    private val TEST_ONLY_MODULES: Set<String> = setOf(
        ":core:testing",
        ":core:testing-android",
    )

    private val FEATURE_ALLOWED: Set<String> = setOf(
        ":core:model",
        ":core:domain",
        ":core:importer",
        ":core:data",
        ":core:security",
        ":core:reminders",
        ":core:designsystem",
        ":core:ui",
    )

    private val ALLOWED: Map<String, Set<String>> = mapOf(
        ":core:model" to emptySet(),
        ":core:domain" to setOf(":core:model"),
        ":core:sync-protocol" to setOf(":core:model"),
        ":core:importer" to setOf(":core:model", ":core:domain", ":core:sync-protocol"),
        ":core:network" to setOf(":core:model", ":core:sync-protocol"),
        ":core:database" to setOf(":core:model"),
        ":core:data" to setOf(
            ":core:model",
            ":core:domain",
            ":core:sync-protocol",
            ":core:importer",
            ":core:network",
            ":core:database",
        ),
        ":core:security" to setOf(":core:model", ":core:data"),
        ":core:reminders" to setOf(":core:model", ":core:domain", ":core:data"),
        ":core:designsystem" to setOf(":core:model"),
        ":core:ui" to setOf(":core:model", ":core:domain", ":core:designsystem"),
        ":benchmark" to setOf(":app"),
        ":core:testing" to setOf(
            ":core:model",
            ":core:domain",
            ":core:sync-protocol",
            ":core:importer",
            ":core:network",
            ":core:database",
            ":core:data",
        ),
        ":core:testing-android" to setOf(
            ":core:model",
            ":core:testing",
            ":core:data",
            ":core:security",
            ":core:reminders",
            ":core:designsystem",
        ),
        ":tooling:lint-rules" to emptySet(),
    )

    /**
     * Checks whether [from] may depend on [to] in [configurationName].
     * Returns null if allowed, or an error message if forbidden.
     */
    fun violationOrNull(
        from: String,
        to: String,
        configurationName: String,
    ): String? {
        if (to == ":tooling:lint-rules" && configurationName == "lintChecks") {
            return if (from == ":tooling:lint-rules") {
                "`$from` may not depend on `$to` (02 §4)"
            } else {
                null
            }
        }

        if (from == to) {
            return null
        }

        if (isApiConfiguration(configurationName)) {
            return "`$from` must use `implementation` instead of `$configurationName` for `$to` (02 §4)"
        }

        if (to in TEST_ONLY_MODULES) {
            val allowedTestConsumer = isTestConfiguration(configurationName) ||
                (from == ":core:testing-android" && to == ":core:testing")
            return if (allowedTestConsumer) {
                null
            } else {
                "`$from` may not depend on test-only module `$to` in `$configurationName` (02 §4)"
            }
        }

        // The app takes the start-up profile `:benchmark` wrote, and packs no code of it.
        val takesProfile = from == ":app" && to == ":benchmark" &&
            configurationName.contains("baselineProfile", ignoreCase = true)
        val allowed = takesProfile || isEdgeAllowed(from, to)
        return if (allowed) null else "`$from` may not depend on `$to` (02 §4)"
    }

    private fun isEdgeAllowed(from: String, to: String): Boolean = when {
        from == ":app" -> to in NON_TEST_CORE_MODULES || to.startsWith(":feature:")
        from.startsWith(":feature:") -> to in FEATURE_ALLOWED
        else -> ALLOWED[from]?.contains(to) == true
    }

    private fun isApiConfiguration(name: String): Boolean =
        name == "api" || name.endsWith("Api")

    private fun isTestConfiguration(name: String): Boolean =
        name.contains("test", ignoreCase = true)
}
