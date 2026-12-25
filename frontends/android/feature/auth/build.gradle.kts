plugins {
    alias(libs.plugins.habitspen.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.habitspen.feature.auth"
}

dependencies {
    implementation(projects.core.security)
}
