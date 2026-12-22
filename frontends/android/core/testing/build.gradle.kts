plugins {
    alias(libs.plugins.habitspen.jvm.library)
}

dependencies {
    implementation(projects.core.model)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}
