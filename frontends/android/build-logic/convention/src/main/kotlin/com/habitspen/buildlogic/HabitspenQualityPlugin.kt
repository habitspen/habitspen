package com.habitspen.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.Lint
import dev.detekt.gradle.Detekt
import dev.detekt.gradle.extensions.DetektExtension
import dev.detekt.gradle.extensions.FailOnSeverity
import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.ExternalModuleDependency
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.artifacts.dsl.LockMode
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/**
 * Shared quality gate applied by every module convention plugin (02 §7.3, 02b §1).
 */
class HabitspenQualityPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        val libs = target.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")

        configureCompiler(target)
        configureDetekt(target, libs)
        configureLint(target)
        configureModuleAndDependencyRules(target)
        configureLocking(target)
        configureResolveDependencies(target)
        configureTests(target)
    }

    private fun configureCompiler(project: Project) {
        project.tasks.withType(KotlinCompilationTask::class.java).configureEach { task ->
            task.compilerOptions {
                allWarningsAsErrors.set(true)
                progressiveMode.set(true)
            }
        }
        project.tasks.withType(KotlinJvmCompile::class.java).configureEach { task ->
            task.compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }

    private fun configureDetekt(project: Project, libs: VersionCatalog) {
        project.pluginManager.apply("dev.detekt")
        project.dependencies.add("detektPlugins", libs.findLibrary("detekt-rules-ktlint").get())

        val baseConfig = project.rootProject.file("config/detekt/detekt.yml")
        val mainOverlay = project.rootProject.file("config/detekt/detekt-main.yml")
        val coreOverlay = project.rootProject.file("config/detekt/detekt-core.yml")
        val isCore = project.path.startsWith(":core:")

        project.extensions.configure(DetektExtension::class.java) { ext ->
            ext.buildUponDefaultConfig.set(true)
            ext.allRules.set(false)
            ext.parallel.set(true)
            ext.ignoreFailures.set(false)
            ext.failOnSeverity.set(FailOnSeverity.Info)
            if (isCore) {
                ext.config.setFrom(baseConfig, coreOverlay)
            } else {
                ext.config.setFrom(baseConfig)
            }
        }

        project.tasks.withType(Detekt::class.java).configureEach { task ->
            task.jvmTarget.set("17")
            if (task.name != "detekt" && !task.name.contains("Test", ignoreCase = true)) {
                if (isCore) {
                    task.config.setFrom(baseConfig, coreOverlay, mainOverlay)
                } else {
                    task.config.setFrom(baseConfig, mainOverlay)
                }
            }
        }

        // Wire check to type-aware detekt tasks (detektMain, detektTest, variant tasks in :app).
        project.tasks.matching { it.name == "check" }.configureEach { checkTask ->
            checkTask.dependsOn(
                project.tasks.withType(Detekt::class.java).matching { task ->
                    task.name != "detekt" && !task.name.contains("AndroidTest", ignoreCase = true)
                },
            )
        }
    }

    private fun configureLint(project: Project) {
        val configureOptions: (Lint) -> Unit = { lint ->
            lint.warningsAsErrors = true
            lint.abortOnError = true
            lint.checkTestSources = true
            lint.disable += listOf(
                "GradleDependency",
                "NewerVersionAvailable",
                "AndroidGradlePluginVersion",
            )
        }

        project.pluginManager.withPlugin("com.android.application") {
            project.extensions.configure(ApplicationExtension::class.java) { app ->
                app.lint(configureOptions)
            }
            if (project.path != LINT_RULES_PATH) {
                project.dependencies.add("lintChecks", project.project(LINT_RULES_PATH))
            }
        }

        project.pluginManager.withPlugin("com.android.library") {
            project.extensions.configure(LibraryExtension::class.java) { lib ->
                lib.lint(configureOptions)
            }
            if (project.path != LINT_RULES_PATH) {
                project.dependencies.add("lintChecks", project.project(LINT_RULES_PATH))
            }
        }

        project.pluginManager.withPlugin("com.android.lint") {
            project.extensions.configure(Lint::class.java, configureOptions)
            if (project.path != LINT_RULES_PATH) {
                project.dependencies.add("lintChecks", project.project(LINT_RULES_PATH))
            }
        }
    }

    private fun configureModuleAndDependencyRules(project: Project) {
        val fromPath = project.path
        val isLintRulesModule = fromPath == LINT_RULES_PATH

        project.configurations.configureEach { config ->
            val configName = config.name

            config.dependencies.whenObjectAdded { dep ->
                when (dep) {
                    is ProjectDependency -> {
                        val violation = ModuleRules.violationOrNull(fromPath, dep.path, configName)
                        if (violation != null) {
                            throw GradleException(violation)
                        }
                    }

                    is ExternalModuleDependency -> {
                        val depGroup = dep.group
                        val depVersion = dep.version
                        if (depVersion != null && isDynamicVersion(depVersion)) {
                            throw GradleException(
                                "Dynamic version '$depGroup:${dep.name}:$depVersion' is forbidden (02 §7.4 / 02b G8)",
                            )
                        }
                        if (!isToolConfiguration(configName) && !isLintRulesModule) {
                            val violation = BannedDependencies.violationOrNull(depGroup, dep.name, configName, fromPath)
                            if (violation != null) {
                                throw GradleException(violation)
                            }
                        } else if (isLintRulesModule && (depGroup == "io.mockk" || depGroup == "org.mockito")) {
                            val violation = BannedDependencies.violationOrNull(depGroup, dep.name, configName)
                            if (violation != null) {
                                throw GradleException(violation)
                            }
                        }
                    }
                }
            }

            config.resolutionStrategy { strategy ->
                if (!isToolConfiguration(configName) && !isLintRulesModule) {
                    strategy.componentSelection { selection ->
                        selection.all { rule ->
                            val violation = BannedDependencies.violationOrNull(
                                rule.candidate.group,
                                rule.candidate.module,
                                configName,
                                fromPath,
                            )
                            if (violation != null) {
                                rule.reject(violation)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun configureLocking(project: Project) {
        project.dependencyLocking { locking ->
            locking.lockAllConfigurations()
            locking.lockMode.set(LockMode.STRICT)
        }
    }

    private fun configureResolveDependencies(project: Project) {
        val resolveTask = project.tasks.register("resolveModuleDependencies") { task ->
            task.notCompatibleWithConfigurationCache(
                "Resolves every configuration in this module for dependency lock and checksum refresh.",
            )
            task.doLast {
                for (config in project.configurations.toList()) {
                    if (config.isCanBeResolved) {
                        config.incoming.resolutionResult.root
                        config.incoming.artifactView { view -> view.lenient(true) }.artifacts.artifactFiles.files
                    }
                }
            }
        }
        project.rootProject.tasks.matching { it.name == "resolveAllDependencies" }.configureEach { rootTask ->
            rootTask.dependsOn(resolveTask)
        }
    }

    private fun configureTests(project: Project) {
        val repoRoot = project.rootProject.layout.projectDirectory.dir("../..").asFile
        val sharedDir = repoRoot.resolve("shared")
        val backendAppDir = repoRoot.resolve("backend/app")
        val flutterLibDir = repoRoot.resolve("frontends/mobile/lib")
        val flutterUiDir = flutterLibDir.resolve("ui")
        val serverFiles = listOf(
            backendAppDir.resolve("config.py"),
            backendAppDir.resolve("schemas.py"),
            backendAppDir.resolve("services/store.py"),
        )

        project.tasks.withType(Test::class.java).configureEach { testTask ->
            testTask.maxParallelForks = 1
            testTask.maxHeapSize = "512m"
            testTask.systemProperty("habitspen.shared", sharedDir.absolutePath)
            testTask.systemProperty("habitspen.backend", backendAppDir.absolutePath)
            testTask.systemProperty("habitspen.flutter", flutterLibDir.absolutePath)
            if (sharedDir.exists()) {
                testTask.inputs.dir(sharedDir)
                    .withPropertyName("habitspenSharedFixtures")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
            val existingServerFiles = serverFiles.filter { it.exists() }
            if (existingServerFiles.isNotEmpty()) {
                testTask.inputs.files(existingServerFiles)
                    .withPropertyName("habitspenServerLimitFiles")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
            if (flutterUiDir.exists()) {
                testTask.inputs.dir(flutterUiDir)
                    .withPropertyName("habitspenFlutterUiReference")
                    .withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }

        // Hook this module's unit test tasks into root :verifyTestCounts.
        project.rootProject.tasks.matching { it.name == "verifyTestCounts" }.configureEach { verifyTask ->
            verifyTask.dependsOn(project.tasks.matching { it.name == "test" || it.name == "testDebugUnitTest" })
        }
    }

    private fun isToolConfiguration(name: String): Boolean =
        TOOL_CONFIG_PREFIXES.any { prefix -> name.startsWith(prefix, ignoreCase = true) }

    private fun isDynamicVersion(version: String): Boolean =
        version.contains("+") ||
            version.contains("-SNAPSHOT") ||
            version.startsWith("latest.") ||
            version.startsWith("[") ||
            version.startsWith("(")

    private companion object {
        const val LINT_RULES_PATH = ":tooling:lint-rules"
        val TOOL_CONFIG_PREFIXES = listOf(
            "detekt",
            "lint",
            "androidLint",
            "kotlinBuildTools",
            "kotlinCompiler",
            "kotlinKlib",
            "kotlinNative",
            "kover",
            "coreLibraryDesugaring",
            "androidJdkImage",
            "_internal",
            "aapt2",
        )
    }
}
