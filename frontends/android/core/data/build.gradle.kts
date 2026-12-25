plugins {
    alias(libs.plugins.habitspen.jvm.library)
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.domain)
    implementation(projects.core.database)
    implementation(projects.core.importer)
    implementation(projects.core.network)
    implementation(projects.core.syncProtocol)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(projects.core.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testRuntimeOnly(libs.junit.platform.launcher)
}

// A restore and a save must work in a small heap, as on a phone (MaximumBackupTest, 04b §6).
tasks.withType<Test>().configureEach {
    maxHeapSize = "64m"
}

// The tests against a real server need Docker and Python, so `check` leaves them out
// (stage-e-sync.md §8). `python scripts/test_live_sync.py --kotlin` runs them.
val liveTests = "**/*LiveTest.class"
val ordinary = tasks.named<Test>("test") { exclude(liveTests) }
tasks.register<Test>("liveSyncTest") {
    description = "Runs the sync tests against the server that scripts/test_live_sync.py started."
    group = "verification"
    testClassesDirs = ordinary.get().testClassesDirs
    classpath = ordinary.get().classpath
    useJUnitPlatform()
    include(liveTests)
    outputs.upToDateWhen { false }
    testLogging { events("passed", "failed", "skipped") }
}

// Measuring coverage runs every test task; this one has no server there.
kover {
    currentProject { instrumentation { disabledForTestTasks.add("liveSyncTest") } }
}
