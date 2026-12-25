plugins {
    alias(libs.plugins.habitspen.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.habitspen.feature.settings"
}

dependencies {
    implementation(projects.core.reminders)
    implementation(projects.core.security)
}

// `LicencesTest` holds the licences page against what the app is built from.
tasks.withType<Test>().configureEach {
    val appLock = rootProject.file("app/gradle.lockfile")
    inputs.file(appLock).withPropertyName("appLock").withPathSensitivity(PathSensitivity.RELATIVE)
    systemProperty("habitspen.appLock", appLock.absolutePath)
}
