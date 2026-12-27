import com.android.build.api.artifact.SingleArtifact

plugins {
    alias(libs.plugins.habitspen.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "com.habitspen.app"
}

// The start-up profile is one committed file that `release` and `preview` both pack, so `check` and
// GitHub build the same app without a phone (stage-f-compare.md §4).
baselineProfile {
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

dependencies {
    baselineProfile(projects.benchmark)

    implementation(projects.core.model)
    implementation(projects.core.domain)
    implementation(projects.core.database)
    implementation(projects.core.data)
    implementation(projects.core.network)
    implementation(projects.core.reminders)
    implementation(projects.core.security)
    implementation(projects.core.designsystem)
    implementation(projects.core.ui)
    implementation(projects.feature.auth)
    implementation(projects.feature.today)
    implementation(projects.feature.tiles)
    implementation(projects.feature.journal)
    implementation(projects.feature.stats)
    implementation(projects.feature.settings)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)

    testImplementation(projects.core.testing)
    testImplementation(projects.core.testingAndroid)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.junit4)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    testRuntimeOnly(libs.androidx.sqlite.bundled.jvm)
    testRuntimeOnly(libs.androidx.sqlite.jvm)
    testRuntimeOnly(libs.junit.platform.launcher)
    testRuntimeOnly(libs.junit.vintage.engine)
}

/** Tells `MergedManifestTest` where the finished manifest of [build] is. */
abstract class MergedManifestArgument : CommandLineArgumentProvider {
    @get:Input
    abstract val build: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val manifest: RegularFileProperty

    override fun asArguments(): Iterable<String> =
        listOf("-Dhabitspen.manifest.${build.get()}=${manifest.get().asFile.absolutePath}")
}

androidComponents {
    onVariants { variant ->
        if (variant.name !in setOf("debug", "preview", "release")) return@onVariants
        val argument = objects.newInstance<MergedManifestArgument>()
        argument.build = variant.name
        argument.manifest = variant.artifacts.get(SingleArtifact.MERGED_MANIFEST)
        tasks.withType<Test>().configureEach { jvmArgumentProviders.add(argument) }
    }
}
