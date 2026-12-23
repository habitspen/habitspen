package com.habitspen.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension

/**
 * Convention plugin for `:feature:*` (02 §7.3): a Compose library with Navigation 3, a ViewModel
 * and the dependencies every feature needs, so a feature's build file only says what is its own.
 * A feature with navigation keys also applies the Kotlin serialization plugin.
 */
class HabitspenAndroidFeaturePlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("habitspen.android.library")
        target.pluginManager.apply("habitspen.android.compose")

        val libs = target.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
        fun library(alias: String) = libs.library(alias)
        fun DependencyAdder.module(path: String) = add(target.dependencies.project(mapOf("path" to path)))

        DependencyAdder(target, "implementation").apply {
            CORE_MODULES.forEach { module(it) }
            add(target.dependencies.platform(library("androidx-compose-bom")))
            MAIN_LIBRARIES.forEach { add(library(it)) }
        }
        DependencyAdder(target, "testImplementation").apply {
            TEST_MODULES.forEach { module(it) }
            add(target.dependencies.platform(library("junit-bom")))
            TEST_LIBRARIES.forEach { add(library(it)) }
        }
        DependencyAdder(target, "debugImplementation").add(library("androidx-compose-ui-test-manifest"))
        DependencyAdder(target, "testRuntimeOnly").apply {
            TEST_RUNTIME_LIBRARIES.forEach { add(library(it)) }
        }
    }

    private fun VersionCatalog.library(alias: String) = findLibrary(alias).orElseThrow {
        IllegalStateException("libs.versions.toml has no library `$alias`")
    }

    private class DependencyAdder(private val project: Project, private val configuration: String) {
        fun add(notation: Any) {
            project.dependencies.add(configuration, notation)
        }
    }

    private companion object {
        val CORE_MODULES = listOf(":core:model", ":core:domain", ":core:data", ":core:designsystem", ":core:ui")
        val TEST_MODULES = listOf(":core:testing", ":core:testing-android")
        val MAIN_LIBRARIES = listOf(
            "androidx-compose-foundation",
            "androidx-compose-ui",
            "androidx-compose-animation",
            "androidx-activity-compose",
            "androidx-lifecycle-viewmodel",
            "androidx-lifecycle-viewmodel-compose",
            "androidx-lifecycle-runtime-compose",
            "androidx-lifecycle-viewmodel-navigation3",
            "androidx-lifecycle-viewmodel-savedstate",
            "androidx-navigation3-runtime",
            "kotlinx-coroutines-core",
            "kotlinx-serialization-json",
        )
        val TEST_LIBRARIES = listOf(
            "kotlinx-coroutines-test",
            "junit-jupiter",
            "kotlin-test-junit5",
            "junit4",
            "robolectric",
            "roborazzi",
            "roborazzi-compose",
            "androidx-compose-ui-test-junit4",
        )
        val TEST_RUNTIME_LIBRARIES = listOf(
            "androidx-sqlite-bundled-jvm",
            "androidx-sqlite-jvm",
            "junit-platform-launcher",
            "junit-vintage-engine",
        )
    }
}
