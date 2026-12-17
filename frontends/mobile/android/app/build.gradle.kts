import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    // The Flutter Gradle Plugin must be applied after the Android and Kotlin Gradle plugins.
    id("dev.flutter.flutter-gradle-plugin")
}

// Release builds (the ones uploaded to Google Play) are signed with the
// owner's upload key, named in android/key.properties. That file and the key
// are git-ignored and stay on the owner's PC (README, "Releasing on Google
// Play"). Without them a release build stops with a message instead of
// signing with the debug key, which Google Play refuses. Debug builds
// (flutter run) never need them.
val uploadKey = Properties().apply {
    val file = rootProject.file("key.properties")
    if (file.exists()) FileInputStream(file).use { load(it) }
}
val hasUploadKey = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all {
    !uploadKey.getProperty(it).isNullOrBlank()
}

android {
    namespace = "com.habitspen.app"
    // Some plugins' Android libraries (androidx.core 1.19) need API 37 to
    // compile against. Use Flutter's default again once it is at least 37.
    compileSdk = maxOf(flutter.compileSdkVersion, 37)
    ndkVersion = flutter.ndkVersion

    compileOptions {
        // Required by flutter_local_notifications for scheduled reminders.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    defaultConfig {
        applicationId = "com.habitspen.app"
        // You can update the following values to match your application needs.
        // For more information, see: https://flutter.dev/to/review-gradle-config.
        minSdk = flutter.minSdkVersion
        targetSdk = flutter.targetSdkVersion
        // Uses the version code from pubspec.yaml. When using split APKs, 1000 * ABI_VERSION
        // is added automatically by Flutter. (https://developer.android.com/studio/build/configure-apk-splits#configure-APK-versions)
        // You can force using the value of versionCode by specifying the `-P force-version-code-ignoring-abi=true`
        // flag during build.
        versionCode = flutter.versionCode
        versionName = flutter.versionName
        multiDexEnabled = true
    }

    signingConfigs {
        create("release") {
            if (hasUploadKey) {
                storeFile = file(uploadKey.getProperty("storeFile"))
                storePassword = uploadKey.getProperty("storePassword")
                keyAlias = uploadKey.getProperty("keyAlias")
                keyPassword = uploadKey.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            if (hasUploadKey) signingConfig = signingConfigs.getByName("release")
        }
    }

    // Weak-phone measurements (docs/architecture/mobile-gotchas.md): a
    // profile build can draw with Impeller's OpenGL ES path, the one phones
    // with older graphics drivers get, instead of Vulkan. Set
    // ORG_GRADLE_PROJECT_hpImpellerBackend=opengles (or -P) for that run.
    // Profile builds only; release builds never read this.
    if (project.findProperty("hpImpellerBackend") == "opengles") {
        sourceSets.getByName("profile").manifest.srcFile("src/profileGles/AndroidManifest.xml")
    }
}

// The first step of every release build: stop here, with what to do, when the
// upload key isn't set up (see the top of this file).
tasks.matching { it.name == "preReleaseBuild" }.configureEach {
    doFirst {
        if (!hasUploadKey) {
            throw GradleException(
                "Release builds are signed with the upload key, and android/key.properties " +
                    "is missing or incomplete (storeFile, storePassword, keyAlias, keyPassword). " +
                    "See README.md, \"Releasing on Google Play\". For a build to try on a phone, " +
                    "use flutter run or flutter build apk --debug.",
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

flutter {
    source = "../.."
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.4")
    // AppCompat themes for the launch screen (see res/values/styles.xml).
    implementation("androidx.appcompat:appcompat:1.7.1")
}
