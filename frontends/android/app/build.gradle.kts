plugins {
    alias(libs.plugins.habitspen.android.application)
}

android {
    namespace = "com.habitspen.app"
}

dependencies {
    implementation(projects.core.model)
    implementation(projects.core.domain)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.activity.compose)
    implementation(libs.kotlinx.coroutines.core)
}
