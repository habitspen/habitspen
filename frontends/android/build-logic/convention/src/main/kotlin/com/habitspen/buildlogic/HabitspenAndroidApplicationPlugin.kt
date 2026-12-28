package com.habitspen.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.GradleException
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile
import java.io.File
import java.util.Properties

/**
 * Convention plugin for the :app Android application module (02 §7.3, §7.6, stage-a-setup.md §2).
 */
class HabitspenAndroidApplicationPlugin : Plugin<Project> {

    override fun apply(target: Project) {
        target.pluginManager.apply("com.android.application")
        target.pluginManager.apply("habitspen.android.compose")
        target.pluginManager.apply("habitspen.quality")

        val appVersionName = target.providers.gradleProperty("habitspen.versionName").get()
        val minAcceptedCode = target.providers.gradleProperty("habitspen.minVersionCode").get().toInt()
        val computedVersionCode = VersionCode.compute(appVersionName, target = 0, minAcceptedCode = minAcceptedCode)

        val abiProperty = target.providers.gradleProperty("habitspen.abi").orNull?.trim().orEmpty()
        val requestedAbis = if (abiProperty.isNotEmpty()) {
            require(abiProperty in SUPPORTED_ABIS) {
                "Unsupported -Phabitspen.abi='$abiProperty'. Expected one of: $SUPPORTED_ABIS"
            }
            listOf(abiProperty)
        } else {
            SUPPORTED_ABIS
        }

        val hasInjectedSigning = INJECTED_SIGNING_PROPS.all {
            !target.providers.gradleProperty(it).orNull.isNullOrBlank()
        }
        val allowUnsignedRelease =
            target.providers.gradleProperty("habitspen.unsignedRelease").orNull == "true"
        val uploadKey = uploadProperties(
            target.rootProject.file("key.properties"),
            unsigned = allowUnsignedRelease,
            injected = hasInjectedSigning,
        )
        val hasUploadKey = UPLOAD_KEY_FIELDS.all { !uploadKey.getProperty(it).isNullOrBlank() }

        target.extensions.configure(ApplicationExtension::class.java) { app ->
            app.compileSdk {
                version = release(COMPILE_SDK_MAJOR) {
                    minorApiLevel = COMPILE_SDK_MINOR
                }
            }
            app.buildToolsVersion = BUILD_TOOLS_VERSION

            app.defaultConfig {
                applicationId = "com.habitspen.app"
                minSdk = MIN_SDK
                targetSdk = TARGET_SDK
                versionName = appVersionName
                versionCode = computedVersionCode
                ndk {
                    abiFilters += requestedAbis
                }
            }

            app.compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }

            app.buildFeatures {
                buildConfig = true
            }

            // Google adds a list of the libraries that only Google can read. Google Play gets it in the
            // bundle; the app file goes without (choice C57).
            app.dependenciesInfo {
                includeInApk = false
                includeInBundle = true
            }

            app.packaging {
                resources.excludes += USELESS_ON_A_PHONE
            }

            app.signingConfigs {
                create("release") { signing ->
                    if (hasUploadKey) {
                        signing.storeFile = target.rootProject.file(uploadKey.getProperty("storeFile"))
                        signing.storePassword = uploadKey.getProperty("storePassword")
                        signing.keyAlias = uploadKey.getProperty("keyAlias")
                        signing.keyPassword = uploadKey.getProperty("keyPassword")
                    }
                }
            }

            app.buildTypes {
                getByName("debug") { buildType ->
                    buildType.applicationIdSuffix = ".next"
                }
                getByName("release") { buildType ->
                    buildType.isMinifyEnabled = true
                    buildType.isShrinkResources = true
                    buildType.proguardFiles(
                        app.getDefaultProguardFile("proguard-android-optimize.txt"),
                        "proguard-rules.pro",
                    )
                    if (hasUploadKey) {
                        buildType.signingConfig = app.signingConfigs.getByName("release")
                    }
                }
                create("preview") { buildType ->
                    buildType.initWith(getByName("release"))
                    buildType.applicationIdSuffix = ".next"
                    buildType.signingConfig = app.signingConfigs.getByName("debug")
                    buildType.matchingFallbacks += listOf("release")
                }
            }

            app.lint {
                checkDependencies = true
            }

            app.testOptions {
                unitTests.isIncludeAndroidResources = true
            }
        }

        separateBenchmarkBuilds(target)

        target.tasks.withType(Test::class.java).configureEach { testTask ->
            testTask.useJUnitPlatform()
        }

        configureOfflineRobolectric(target)

        // Host JVM unit tests need the JVM sqlite-bundled artifact rather than Android AARs.
        target.configurations
            .matching { it.name.endsWith("UnitTestRuntimeClasspath") }
            .configureEach { config ->
                config.exclude(mapOf("group" to "androidx.sqlite", "module" to "sqlite-bundled-android"))
                config.exclude(mapOf("group" to "androidx.sqlite", "module" to "sqlite-android"))
            }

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

        val guardedReleaseTasks = setOf(
            "validateSigningRelease",
            "packageRelease",
            "packageReleaseBundle",
            "assembleRelease",
            "bundleRelease",
        )
        target.tasks.matching { it.name in guardedReleaseTasks }.configureEach { releaseTask ->
            releaseTask.doFirst {
                if (!hasUploadKey && !hasInjectedSigning && !allowUnsignedRelease) {
                    throw GradleException(
                        "Release builds require frontends/android/key.properties, injected signing " +
                            "properties, or -Phabitspen.unsignedRelease=true. Never falls back to debug signing.",
                    )
                }
            }
        }
    }

    /**
     * The builds the start-up profile is made with install beside everything else, under an ID of
     * their own. Those made from `release` would otherwise carry today's app's ID: installing one
     * would replace it, and the test run would uninstall it at its end.
     */
    private fun separateBenchmarkBuilds(target: Project) {
        target.extensions.configure(ApplicationAndroidComponentsExtension::class.java) { components ->
            components.onVariants { variant ->
                val buildType = variant.buildType.orEmpty()
                if (BENCHMARK_BUILD_PREFIXES.any { buildType.startsWith(it) }) {
                    variant.applicationId.set(BENCHMARK_APPLICATION_ID)
                }
            }
        }
    }

    private companion object {
        const val BENCHMARK_APPLICATION_ID = "com.habitspen.app.bench"
        val BENCHMARK_BUILD_PREFIXES = listOf("benchmark", "nonMinified")
        const val COMPILE_SDK_MAJOR = 37
        const val COMPILE_SDK_MINOR = 1
        const val BUILD_TOOLS_VERSION = "36.0.0"
        const val MIN_SDK = 26
        const val TARGET_SDK = 36
        val SUPPORTED_ABIS = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        val USELESS_ON_A_PHONE = setOf(
            "kotlin-tooling-metadata.json",
            "DebugProbesKt.bin",
            "META-INF/*.version",
        )
        val UPLOAD_KEY_FIELDS = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
        val INJECTED_SIGNING_PROPS = listOf(
            "android.injected.signing.store.file",
            "android.injected.signing.store.password",
            "android.injected.signing.key.alias",
            "android.injected.signing.key.password",
        )
    }
}

internal fun uploadProperties(file: File, unsigned: Boolean, injected: Boolean): Properties = Properties().apply {
    if (!unsigned && !injected && file.exists()) file.inputStream().use { load(it) }
}
