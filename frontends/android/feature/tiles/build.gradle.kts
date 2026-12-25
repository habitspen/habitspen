plugins {
    alias(libs.plugins.habitspen.android.feature)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.habitspen.feature.tiles"
}

dependencies {
    implementation(projects.core.reminders)
}
