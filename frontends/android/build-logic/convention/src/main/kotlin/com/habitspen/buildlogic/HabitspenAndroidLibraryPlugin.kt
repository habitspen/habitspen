package com.habitspen.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/**
 * Convention plugin for Android library modules (02 §7.3, stage-b.md §2).
 */
class HabitspenAndroidLibraryPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("com.android.library")
        target.pluginManager.apply("habitspen.quality")

        target.extensions.configure(LibraryExtension::class.java) { lib ->
            lib.compileSdk {
                version = release(COMPILE_SDK_MAJOR) {
                    minorApiLevel = COMPILE_SDK_MINOR
                }
            }
            lib.buildToolsVersion = BUILD_TOOLS_VERSION
            lib.defaultConfig {
                minSdk = MIN_SDK
            }
            lib.compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            lib.testOptions {
                unitTests.isIncludeAndroidResources = true
            }
        }

        target.extensions.configure(KotlinAndroidProjectExtension::class.java) { kotlinExt ->
            kotlinExt.explicitApi()
        }

        target.tasks.withType(Test::class.java).configureEach { testTask ->
            testTask.useJUnitPlatform()
        }

        configureOfflineRobolectric(target)

        target.afterEvaluate {
            val hasCoroutinesTest = target.configurations.findByName("testImplementation")
                ?.allDependencies
                ?.any { it.group == "org.jetbrains.kotlinx" && it.name == "kotlinx-coroutines-test" } == true
            if (hasCoroutinesTest) {
                target.tasks.withType(KotlinJvmCompile::class.java)
                    .matching { it.name.contains("UnitTest", ignoreCase = true) }
                    .configureEach { compileTask ->
                        compileTask.compilerOptions {
                            optIn.add("kotlinx.coroutines.ExperimentalCoroutinesApi")
                        }
                    }
            }
        }
    }

    private companion object {
        const val COMPILE_SDK_MAJOR = 37
        const val COMPILE_SDK_MINOR = 1
        const val BUILD_TOOLS_VERSION = "36.0.0"
        const val MIN_SDK = 26
    }
}
