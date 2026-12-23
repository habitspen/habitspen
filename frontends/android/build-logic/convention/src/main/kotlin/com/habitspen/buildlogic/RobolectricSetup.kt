package com.habitspen.buildlogic

import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.tasks.Copy
import org.gradle.api.tasks.testing.Test

/**
 * Copies the locked `android-all-instrumented` jar to `build/robolectric` and forces Robolectric
 * offline so unit tests never download binaries past dependency verification (stage-b.md §2).
 */
internal fun configureOfflineRobolectric(project: Project) {
    val libs = project.extensions.getByType(VersionCatalogsExtension::class.java).named("libs")
    val robolectricRuntime = project.configurations.create("robolectricRuntime") { config ->
        config.isCanBeConsumed = false
        config.isCanBeResolved = true
        config.isTransitive = false
    }
    project.dependencies.add(robolectricRuntime.name, libs.findLibrary("robolectric-android-all").get())

    val robolectricDir = project.layout.buildDirectory.dir("robolectric")
    val prepareTask = project.tasks.register("prepareRobolectricDependencies", Copy::class.java) { task ->
        task.from(robolectricRuntime)
        task.into(robolectricDir)
    }

    project.tasks.withType(Test::class.java).configureEach { testTask ->
        testTask.dependsOn(prepareTask)
        testTask.maxHeapSize = "1024m"
        testTask.systemProperty("robolectric.offline", "true")
        testTask.systemProperty("robolectric.dependency.dir", robolectricDir.get().asFile.absolutePath)
    }
}
