plugins {
    alias(libs.plugins.habitspen.jvm.library)
}

dependencies {
    compileOnly(libs.android.lint.api)
    compileOnly(libs.android.lint.checks)

    testImplementation(libs.android.lint.tests)
    testImplementation(libs.android.lint.cli)
    testImplementation(libs.android.lint.api)
    testImplementation(libs.junit4)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.named<Jar>("jar") {
    manifest {
        attributes("Lint-Registry-v2" to "com.habitspen.tooling.lintrules.HabitsLintRegistry")
    }
}
