plugins {
    alias(libs.plugins.habitspen.android.library)
    alias(libs.plugins.habitspen.android.compose)
}

android {
    namespace = "com.habitspen.core.testingandroid"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.testing)
    implementation(projects.core.data)
    implementation(projects.core.designsystem)
    implementation(projects.core.security)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.test.junit4)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.junit4)
    implementation(libs.robolectric)
    implementation(libs.roborazzi)
    implementation(libs.roborazzi.compose)
}
