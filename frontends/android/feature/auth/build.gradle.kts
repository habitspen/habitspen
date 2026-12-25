plugins {
    alias(libs.plugins.habitspen.android.feature)
}

android {
    namespace = "com.habitspen.feature.auth"
}

dependencies {
    implementation(projects.core.security)
}
