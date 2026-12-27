package com.habitspen.buildlogic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModuleRulesTest {

    @Test
    fun `allowed edges pass`() {
        assertNull(ModuleRules.violationOrNull(":core:domain", ":core:model", "implementation"))
        assertNull(ModuleRules.violationOrNull(":core:data", ":core:database", "implementation"))
        assertNull(ModuleRules.violationOrNull(":feature:today", ":core:data", "implementation"))
        assertNull(ModuleRules.violationOrNull(":app", ":feature:today", "implementation"))
        assertNull(ModuleRules.violationOrNull(":app", ":core:model", "implementation"))
        assertNull(ModuleRules.violationOrNull(":app", ":core:database", "implementation"))
        assertNull(ModuleRules.violationOrNull(":core:model", ":core:testing", "testImplementation"))
        assertNull(ModuleRules.violationOrNull(":core:testing", ":core:model", "implementation"))
        assertNull(ModuleRules.violationOrNull(":core:domain", ":core:testing", "testImplementation"))
        assertNull(ModuleRules.violationOrNull(":core:testing-android", ":core:model", "implementation"))
        assertNull(ModuleRules.violationOrNull(":core:testing-android", ":core:testing", "implementation"))
        assertNull(ModuleRules.violationOrNull(":app", ":tooling:lint-rules", "lintChecks"))
        assertNull(ModuleRules.violationOrNull(":core:model", ":tooling:lint-rules", "lintChecks"))
    }

    @Test
    fun `feature depending on another feature fails with 02 section 4 message`() {
        val error = ModuleRules.violationOrNull(":feature:today", ":feature:journal", "implementation")
        assertEquals("`:feature:today` may not depend on `:feature:journal` (02 §4)", error)
    }

    @Test
    fun `feature depending on database fails`() {
        val error = ModuleRules.violationOrNull(":feature:today", ":core:database", "implementation")
        assertEquals("`:feature:today` may not depend on `:core:database` (02 §4)", error)
    }

    @Test
    fun `core model cannot depend on anything`() {
        val error = ModuleRules.violationOrNull(":core:model", ":core:domain", "implementation")
        assertEquals("`:core:model` may not depend on `:core:domain` (02 §4)", error)
    }

    @Test
    fun `api configuration is forbidden for project dependencies`() {
        val error = ModuleRules.violationOrNull(":core:domain", ":core:model", "api")
        assertNotNull(error)
        assertTrue(error.contains("implementation"))
    }

    @Test
    fun `test-only module in implementation fails`() {
        val error = ModuleRules.violationOrNull(":core:domain", ":core:testing", "implementation")
        assertNotNull(error)
        assertTrue(error.contains("test-only"))
    }

    @Test
    fun `the app takes the profile from benchmark and nothing else`() {
        assertNull(ModuleRules.violationOrNull(":app", ":benchmark", "baselineProfile"))
        assertNotNull(ModuleRules.violationOrNull(":app", ":benchmark", "implementation"))
        assertNotNull(ModuleRules.violationOrNull(":feature:today", ":benchmark", "baselineProfile"))
    }

    @Test
    fun `lint-rules cannot depend on itself`() {
        val error = ModuleRules.violationOrNull(":tooling:lint-rules", ":tooling:lint-rules", "lintChecks")
        assertNotNull(error)
    }
}
