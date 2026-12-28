import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `java-gradle-plugin`
    alias(libs.plugins.kotlin.jvm)
}

group = "com.habitspen.buildlogic"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
        progressiveMode.set(true)
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

dependencies {
    implementation(libs.android.gradlePlugin)
    implementation(libs.kotlin.gradlePlugin)
    implementation(libs.kotlin.compose.gradlePlugin)
    implementation(libs.detekt.gradlePlugin)
    implementation(libs.kover.gradlePlugin)
    implementation(libs.roborazzi.gradlePlugin)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    maxParallelForks = 1
    maxHeapSize = "512m"
    testLogging {
        events(TestLogEvent.FAILED)
        exceptionFormat = TestExceptionFormat.FULL
        showExceptions = true
        showCauses = true
        showStackTraces = true
    }
}

gradlePlugin {
    plugins {
        register("habitspenQuality") {
            id = "habitspen.quality"
            implementationClass = "com.habitspen.buildlogic.HabitspenQualityPlugin"
        }
        register("habitspenJvmLibrary") {
            id = "habitspen.jvm.library"
            implementationClass = "com.habitspen.buildlogic.HabitspenJvmLibraryPlugin"
        }
        register("habitspenAndroidLibrary") {
            id = "habitspen.android.library"
            implementationClass = "com.habitspen.buildlogic.HabitspenAndroidLibraryPlugin"
        }
        register("habitspenAndroidCompose") {
            id = "habitspen.android.compose"
            implementationClass = "com.habitspen.buildlogic.HabitspenAndroidComposePlugin"
        }
        register("habitspenAndroidFeature") {
            id = "habitspen.android.feature"
            implementationClass = "com.habitspen.buildlogic.HabitspenAndroidFeaturePlugin"
        }
        register("habitspenAndroidApplication") {
            id = "habitspen.android.application"
            implementationClass = "com.habitspen.buildlogic.HabitspenAndroidApplicationPlugin"
        }
        register("habitspenRoot") {
            id = "habitspen.root"
            implementationClass = "com.habitspen.buildlogic.HabitspenRootPlugin"
        }
    }
}
