package com.habitspen.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

/**
 * Convention plugin for modules using Jetpack Compose (02 §7.3).
 */
class HabitspenAndroidComposePlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        val stabilityFile = target.rootProject.layout.projectDirectory.file("config/compose/stability.conf")
        if (stabilityFile.asFile.exists()) {
            target.extensions.configure(ComposeCompilerGradlePluginExtension::class.java) { ext ->
                ext.stabilityConfigurationFiles.add(stabilityFile)
            }
        }
    }
}
