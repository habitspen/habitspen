plugins {
    alias(libs.plugins.habitspen.jvm.library)
}

dependencies {
    testImplementation(projects.core.testing)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}
