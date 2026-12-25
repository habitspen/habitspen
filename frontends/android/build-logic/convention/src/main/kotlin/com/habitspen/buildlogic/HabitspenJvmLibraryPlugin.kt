package com.habitspen.buildlogic

import kotlinx.kover.gradle.plugin.dsl.AggregationType
import kotlinx.kover.gradle.plugin.dsl.CoverageUnit
import kotlinx.kover.gradle.plugin.dsl.KoverProjectExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/**
 * Convention plugin for plain Kotlin/JVM library modules (02 §7.3, stage-a-setup.md §3).
 */
class HabitspenJvmLibraryPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("org.jetbrains.kotlin.jvm")
        target.pluginManager.apply("com.android.lint")
        target.pluginManager.apply("org.jetbrains.kotlinx.kover")
        target.pluginManager.apply("habitspen.quality")

        target.extensions.configure(JavaPluginExtension::class.java) { javaExt ->
            javaExt.sourceCompatibility = JavaVersion.VERSION_17
            javaExt.targetCompatibility = JavaVersion.VERSION_17
        }

        target.extensions.configure(KotlinJvmProjectExtension::class.java) { kotlinExt ->
            kotlinExt.explicitApi()
            kotlinExt.compilerOptions {
                freeCompilerArgs.add("-Xjdk-release=17")
            }
        }

        target.tasks.withType(Test::class.java).configureEach { testTask ->
            testTask.useJUnitPlatform()
        }

        CoverageFloors.floorFor(target.path)?.let { floor ->
            target.extensions.configure(KoverProjectExtension::class.java) { kover ->
                kover.reports { reports ->
                    // The shapes of requests and answers hold no decisions: nearly every branch in them
                    // is written by the serialization plugin. What works on them is measured.
                    reports.filters { filters ->
                        filters.excludes { it.annotatedBy("kotlinx.serialization.Serializable") }
                    }
                    reports.verify { verify ->
                        verify.rule("Minimum line and branch coverage (02b §3.8 / G7)") { rule ->
                            rule.minBound(
                                floor.linePercent,
                                CoverageUnit.LINE,
                                AggregationType.COVERED_PERCENTAGE,
                            )
                            rule.minBound(
                                floor.branchPercent,
                                CoverageUnit.BRANCH,
                                AggregationType.COVERED_PERCENTAGE,
                            )
                        }
                    }
                }
            }
            target.tasks.matching { it.name == "check" }.configureEach { checkTask ->
                checkTask.dependsOn("koverVerify")
            }
        }

        // Only opt test compilations into ExperimentalCoroutinesApi when kotlinx-coroutines-test
        // is actually declared, because an unresolved opt-in marker is an error under -Werror.
        target.afterEvaluate {
            val hasCoroutinesTest = target.configurations.findByName("testImplementation")
                ?.allDependencies
                ?.any { it.group == "org.jetbrains.kotlinx" && it.name == "kotlinx-coroutines-test" } == true
            if (hasCoroutinesTest) {
                target.tasks.withType(KotlinJvmCompile::class.java)
                    .matching { it.name == "compileTestKotlin" }
                    .configureEach { compileTask ->
                        compileTask.compilerOptions {
                            optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
                        }
                    }
            }
        }
    }
}
