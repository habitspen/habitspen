package com.habitspen.buildlogic

import io.github.takahirom.roborazzi.RoborazziExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

/**
 * Convention plugin for modules using Jetpack Compose (02 §7.3, 02b G6, stage-b.md §8).
 */
class HabitspenAndroidComposePlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

        val stabilityFile = target.rootProject.layout.projectDirectory.file("config/compose/stability.conf")
        val reportsDir = target.layout.buildDirectory.dir("compose-reports")
        target.extensions.configure(ComposeCompilerGradlePluginExtension::class.java) { ext ->
            if (stabilityFile.asFile.exists()) {
                ext.stabilityConfigurationFiles.add(stabilityFile)
            }
        }

        // Write Compose stability reports for main debug compilation only so unit test compiles
        // never overwrite the main `*-classes.txt` report checked by G6.
        val reportsPath = reportsDir.get().asFile.absolutePath
        target.tasks.withType(KotlinCompile::class.java)
            .matching { it.name == "compileDebugKotlin" }
            .configureEach { compileTask ->
                compileTask.compilerOptions.freeCompilerArgs.addAll(
                    "-P",
                    "plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=$reportsPath",
                )
            }

        val checkStability = target.tasks.register("checkComposeStability", CheckComposeStabilityTask::class.java) { task ->
            task.reportsDirectory.set(reportsDir)
            task.dependsOn(
                target.tasks.matching { it.name == "compileDebugKotlin" },
            )
            task.outputs.upToDateWhen { false }
        }

        target.tasks.matching { it.name == "check" }.configureEach { checkTask ->
            checkTask.dependsOn(checkStability)
        }

        if (target.path != TESTING_ANDROID_PATH) {
            target.pluginManager.apply("io.github.takahirom.roborazzi")
            target.extensions.configure(RoborazziExtension::class.java) { roborazzi ->
                roborazzi.outputDir.set(target.layout.projectDirectory.dir("src/test/screenshots"))
            }
            target.tasks.matching { it.name == "check" }.configureEach { checkTask ->
                checkTask.dependsOn(target.tasks.matching { it.name == "verifyRoborazziDebug" })
            }
        }
    }

    private companion object {
        const val TESTING_ANDROID_PATH = ":core:testing-android"
    }
}

abstract class CheckComposeStabilityTask : DefaultTask() {
    @get:Optional
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val reportsDirectory: DirectoryProperty

    @TaskAction
    fun run() {
        val dir = reportsDirectory.asFile.orNull ?: return
        val violations = ComposeStabilityChecker.findViolations(dir)
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Compose stability check failed (02b G6 / stage-b.md S2):\n" +
                    violations.joinToString("\n"),
            )
        }
    }
}
